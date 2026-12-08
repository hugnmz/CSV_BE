import { mediaUploadApi } from '../../api/mediaUploadApi';
import {
  MULTIPART_CHUNK_BYTES,
  type UploadCredentialsResponse,
} from '../../types/media.types';

const MAX_CONCURRENT_PARTS = 3;
const MAX_PART_RETRIES = 3;

/**
 * Thực thi upload trực tiếp từ trình duyệt lên MinIO (không đi qua Backend API):
 * - Chế độ POST: S3 POST Policy đơn (file <= 10 MiB).
 * - Chế độ MULTIPART: chia chunk 5 MiB, tối đa 3 part song song, đối soát & retry từng part khi mất mạng.
 */
export const directUploadClient = {
  async upload(
    file: File,
    uploadId: string,
    credentials: UploadCredentialsResponse,
    signal: AbortSignal,
    onProgress: (fraction: number) => void,
  ): Promise<void> {
    if (credentials.mode === 'POST') {
      await uploadSinglePost(file, credentials, signal, onProgress);
      return;
    }
    await uploadMultipartResumable(file, uploadId, credentials, signal, onProgress);
  },
};

function uploadSinglePost(
  file: File,
  credentials: UploadCredentialsResponse,
  signal: AbortSignal,
  onProgress: (fraction: number) => void,
): Promise<void> {
  if (!credentials.url) {
    return Promise.reject(new Error('MISSING_POST_URL'));
  }

  return new Promise((resolve, reject) => {
    if (signal.aborted) {
      reject(new DOMException('Aborted', 'AbortError'));
      return;
    }

    const form = new FormData();
    // Thứ tự chuẩn S3 POST Policy: toàn bộ policy fields đứng trước trường file
    for (const [key, value] of Object.entries(credentials.formFields)) {
      form.append(key, value);
    }
    form.append('file', file);

    const xhr = new XMLHttpRequest();
    xhr.open('POST', credentials.url!, true);

    const onAbort = () => xhr.abort();
    signal.addEventListener('abort', onAbort, { once: true });

    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable && event.total > 0) {
        onProgress(Math.min(1, event.loaded / event.total));
      }
    };

    xhr.onload = () => {
      signal.removeEventListener('abort', onAbort);
      if (xhr.status >= 200 && xhr.status < 300) {
        onProgress(1);
        resolve();
      } else {
        reject(new Error(`MINIO_POST_FAILED_${xhr.status}`));
      }
    };

    xhr.onerror = () => {
      signal.removeEventListener('abort', onAbort);
      reject(new Error('NETWORK_ERROR'));
    };

    xhr.onabort = () => {
      signal.removeEventListener('abort', onAbort);
      reject(new DOMException('Aborted', 'AbortError'));
    };

    xhr.send(form);
  });
}

async function uploadMultipartResumable(
  file: File,
  uploadId: string,
  credentials: UploadCredentialsResponse,
  signal: AbortSignal,
  onProgress: (fraction: number) => void,
): Promise<void> {
  const partSize = credentials.partSize > 0 ? credentials.partSize : MULTIPART_CHUNK_BYTES;
  const totalParts = Math.max(1, Math.ceil(file.size / partSize));

  // Đối soát các part đã tải thành công trên server để chỉ tải lại part bị thiếu khi mất mạng
  const serverStatus = await mediaUploadApi.getMultipartParts(uploadId, signal);
  if (serverStatus.completed) {
    onProgress(1);
    return;
  }

  const completedMap = new Map<number, string>();
  const partLoaded = new Map<number, number>();
  for (const part of serverStatus.parts) {
    completedMap.set(part.partNumber, part.etag);
    partLoaded.set(part.partNumber, part.size);
  }

  const emitProgress = () => {
    let loaded = 0;
    for (const bytes of partLoaded.values()) loaded += bytes;
    onProgress(file.size > 0 ? Math.min(1, loaded / file.size) : 1);
  };
  emitProgress();

  // Xác định danh sách số thứ tự các part còn thiếu
  const pendingNumbers: number[] = [];
  for (let p = 1; p <= totalParts; p++) {
    if (!completedMap.has(p)) pendingNumbers.push(p);
  }

  if (pendingNumbers.length > 0) {
    // Xin lô presigned PUT URL cho các part chưa tải
    let urlMap = new Map<number, string>();
    const refreshUrls = async (numbers: number[]) => {
      const res = await mediaUploadApi.getPartUrls(uploadId, numbers, signal);
      urlMap = new Map(res.urls.map((item) => [item.partNumber, item.url]));
    };
    await refreshUrls(pendingNumbers);

    // Chạy tối đa 3 part song song với retry + exponential backoff có jitter cho từng part
    let cursor = 0;
    const worker = async () => {
      while (cursor < pendingNumbers.length) {
        if (signal.aborted) throw new DOMException('Aborted', 'AbortError');
        const partNumber = pendingNumbers[cursor++];
        const start = (partNumber - 1) * partSize;
        const end = Math.min(start + partSize, file.size);
        const chunk = file.slice(start, end);

        let etag = '';
        let lastError: unknown;
        for (let attempt = 1; attempt <= MAX_PART_RETRIES; attempt++) {
          try {
            let signedUrl = urlMap.get(partNumber);
            if (!signedUrl) {
              await refreshUrls([partNumber]);
              signedUrl = urlMap.get(partNumber);
            }
            if (!signedUrl) throw new Error('MISSING_PART_URL');

            etag = await putPartWithProgress(signedUrl, chunk, signal, (loaded) => {
              partLoaded.set(partNumber, loaded);
              emitProgress();
            });
            lastError = undefined;
            break;
          } catch (err) {
            if (signal.aborted) throw err;
            lastError = err;
            if (attempt < MAX_PART_RETRIES) {
              // Exponential backoff có jitter trước khi thử lại part lỗi
              const jitter = Math.floor(Math.random() * 400);
              await sleep((1 << (attempt - 1)) * 800 + jitter, signal);
              // Xin lại URL mới đề phòng presigned URL vừa hết hạn
              await refreshUrls([partNumber]);
            }
          }
        }

        if (lastError) throw lastError;
        completedMap.set(partNumber, etag);
        partLoaded.set(partNumber, chunk.size);
        emitProgress();
      }
    };

    const workers = Array.from({ length: Math.min(MAX_CONCURRENT_PARTS, pendingNumbers.length) }, () => worker());
    await Promise.all(workers);
  }

  // Gửi lệnh complete lũy đẳng theo đúng thứ tự part 1..N
  const orderedParts = Array.from(completedMap.entries())
    .sort((a, b) => a[0] - b[0])
    .map(([partNumber, etag]) => ({ partNumber, etag }));

  await mediaUploadApi.completeMultipart(uploadId, orderedParts, signal);
  onProgress(1);
}

function putPartWithProgress(
  url: string,
  chunk: Blob,
  signal: AbortSignal,
  onProgress: (loadedBytes: number) => void,
): Promise<string> {
  return new Promise((resolve, reject) => {
    if (signal.aborted) {
      reject(new DOMException('Aborted', 'AbortError'));
      return;
    }

    const xhr = new XMLHttpRequest();
    xhr.open('PUT', url, true);

    const onAbort = () => xhr.abort();
    signal.addEventListener('abort', onAbort, { once: true });

    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable) onProgress(event.loaded);
    };

    xhr.onload = () => {
      signal.removeEventListener('abort', onAbort);
      if (xhr.status >= 200 && xhr.status < 300) {
        const rawEtag = xhr.getResponseHeader('ETag') || xhr.getResponseHeader('etag') || '';
        const cleanEtag = rawEtag.replaceAll('"', '').trim();
        if (!cleanEtag) {
          reject(new Error('MISSING_ETAG_HEADER'));
          return;
        }
        resolve(cleanEtag);
      } else {
        reject(new Error(`MINIO_PART_FAILED_${xhr.status}`));
      }
    };

    xhr.onerror = () => {
      signal.removeEventListener('abort', onAbort);
      reject(new Error('NETWORK_ERROR'));
    };

    xhr.onabort = () => {
      signal.removeEventListener('abort', onAbort);
      reject(new DOMException('Aborted', 'AbortError'));
    };

    xhr.send(chunk);
  });
}

function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal.aborted) {
      reject(new DOMException('Aborted', 'AbortError'));
      return;
    }
    const onAbort = () => {
      clearTimeout(timer);
      reject(new DOMException('Aborted', 'AbortError'));
    };
    const timer = setTimeout(() => {
      signal.removeEventListener('abort', onAbort);
      resolve();
    }, ms);
    signal.addEventListener('abort', onAbort, { once: true });
  });
}
