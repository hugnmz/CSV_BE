import { mediaUploadApi } from '../../api/mediaUploadApi';
import {
  formatMediaError,
  MAX_LISTING_MEDIA_COUNT,
  validateMediaFile,
  type MediaUploadItem,
  type UploadPurpose,
} from '../../types/media.types';
import { computeFileSha256, optimizeListingImage } from './mediaCrypto';
import { directUploadClient } from './DirectUploadClient';

const HEARTBEAT_INTERVAL_MS = 60_000;
const POLL_INTERVAL_MS = 1_500;
const LIGHT_POLL_TIMEOUT_MS = 3 * 60_000;
const VIDEO_POLL_TIMEOUT_MS = 15 * 60_000;

type Listener = (items: MediaUploadItem[]) => void;

/**
 * Bộ quản lý phiên upload gắn với vòng đời 1 form soạn thảo (bài đăng hoặc chat).
 * - Tự tạo UploadSession, duy trì heartbeat mỗi 60s.
 * - Quản lý tối đa 15 tệp cho bài đăng, thu hồi ObjectURL, hỗ trợ retry lũy đẳng và sắp xếp thứ tự.
 * - Khi đóng form mà chưa đăng thành công: hủy toàn bộ request đang chạy và đóng session trên server.
 */
export class MediaUploadManager {
  private readonly purpose: UploadPurpose;
  private readonly conversationId?: string;
  private readonly listeners = new Set<Listener>();
  private readonly controllers = new Map<string, AbortController>();

  private sessionId: string | null = null;
  private sessionPromise: Promise<string> | null = null;
  private heartbeatTimer: ReturnType<typeof setInterval> | null = null;
  private disposed = false;
  private items: MediaUploadItem[] = [];

  constructor(purpose: UploadPurpose, conversationId?: string) {
    this.purpose = purpose;
    this.conversationId = conversationId;
  }

  subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    listener(this.items);
    return () => this.listeners.delete(listener);
  }

  getItems(): MediaUploadItem[] {
    return this.items;
  }

  // Thêm danh sách tệp mới; trả về danh sách thông báo lỗi sơ bộ (nếu có tệp vượt giới hạn hoặc sai định dạng)
  addFiles(files: FileList | File[]): string[] {
    if (this.disposed) return [];
    const errors: string[] = [];
    const list = Array.from(files);

    for (const file of list) {
      if (this.purpose === 'LISTING' && this.items.length >= MAX_LISTING_MEDIA_COUNT) {
        errors.push(`Mỗi bài đăng chỉ được đính kèm tối đa ${MAX_LISTING_MEDIA_COUNT} tệp.`);
        break;
      }

      const check = validateMediaFile(file);
      if (!check.ok) {
        errors.push(`${file.name}: ${check.message}`);
        continue;
      }

      const localId = crypto.randomUUID();
      const previewUrl = check.kind === 'IMAGE' || check.kind === 'VIDEO'
        ? URL.createObjectURL(file)
        : null;

      const item: MediaUploadItem = {
        localId,
        requestId: crypto.randomUUID(),
        file,
        filename: file.name,
        mimeType: check.mimeType,
        fileSize: file.size,
        kind: check.kind,
        stage: 'PREPARING',
        progress: 0,
        previewUrl,
        uploadId: null,
        mediaAssetId: null,
        chatAttachmentId: this.purpose === 'CHAT' ? crypto.randomUUID() : null,
        errorMessage: null,
        retryable: false,
      };

      this.items = [...this.items, item];
      this.emit();
      void this.runUpload(localId);
    }

    return errors;
  }

  // Thử lại lượt upload bị lỗi mạng (giữ nguyên requestId/uploadId để server xử lý lũy đẳng và resume part)
  retryItem(localId: string): void {
    const item = this.items.find((x) => x.localId === localId);
    if (!item || !item.retryable || this.disposed) return;
    this.patchItem(localId, { stage: 'PREPARING', errorMessage: null, retryable: false });
    void this.runUpload(localId);
  }

  // Xóa 1 tệp khỏi danh sách: ngắt request đang truyền, thu hồi ObjectURL và báo cancel lên server
  removeItem(localId: string): void {
    const target = this.items.find((x) => x.localId === localId);
    if (!target) return;

    this.controllers.get(localId)?.abort();
    this.controllers.delete(localId);

    if (target.previewUrl) {
      URL.revokeObjectURL(target.previewUrl);
    }

    this.items = this.items.filter((x) => x.localId !== localId);
    this.emit();

    if (target.uploadId && target.stage !== 'CANCELLED') {
      void mediaUploadApi.cancelUpload(target.uploadId).catch(() => undefined);
    }
  }

  // Đổi thứ tự tệp bằng nút bấm (đảm bảo WCAG 2.2 AA không phụ thuộc duy nhất thao tác kéo thả)
  moveItem(localId: string, direction: 'up' | 'down'): void {
    const idx = this.items.findIndex((x) => x.localId === localId);
    if (idx < 0) return;
    const targetIdx = direction === 'up' ? idx - 1 : idx + 1;
    if (targetIdx < 0 || targetIdx >= this.items.length) return;

    const next = [...this.items];
    const [moved] = next.splice(idx, 1);
    next.splice(targetIdx, 0, moved);
    this.items = next;
    this.emit();
  }

  // Giải phóng tài nguyên khi đóng form: nếu chưa đăng bài thành công thì hủy toàn bộ session chưa binding
  dispose(submittedSuccessfully: boolean): void {
    if (this.disposed) return;
    this.disposed = true;

    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }

    for (const controller of this.controllers.values()) {
      controller.abort();
    }
    this.controllers.clear();

    for (const item of this.items) {
      if (item.previewUrl) {
        URL.revokeObjectURL(item.previewUrl);
      }
    }
    this.items = [];
    this.emit();

    if (!submittedSuccessfully && this.sessionId) {
      const sid = this.sessionId;
      void mediaUploadApi.cancelSession(sid).catch(() => undefined);
    }
  }

  private async ensureSession(signal: AbortSignal): Promise<string> {
    if (this.sessionId) return this.sessionId;
    if (!this.sessionPromise) {
      this.sessionPromise = (async () => {
        const res = this.purpose === 'CHAT' && this.conversationId
          ? await mediaUploadApi.createChatSession(this.conversationId, signal)
          : await mediaUploadApi.createListingSession(signal);
        this.sessionId = res.id;
        this.startHeartbeat(res.id);
        return res.id;
      })();
    }
    try {
      return await this.sessionPromise;
    } catch (err) {
      this.sessionPromise = null;
      throw err;
    }
  }

  private startHeartbeat(sessionId: string): void {
    if (this.heartbeatTimer || this.disposed) return;
    this.heartbeatTimer = setInterval(() => {
      if (this.disposed) return;
      void mediaUploadApi.heartbeatSession(sessionId).catch(() => undefined);
    }, HEARTBEAT_INTERVAL_MS);
  }

  private async runUpload(localId: string): Promise<void> {
    const controller = new AbortController();
    this.controllers.set(localId, controller);

    try {
      const current = this.findItem(localId);
      if (!current) return;

      // Bước 1: Tiền xử lý (nén/resize ảnh bài đăng) và tính SHA-256 theo chunk trên đúng tệp sẽ upload
      let uploadFile = current.file;
      if (this.purpose === 'LISTING' && current.kind === 'IMAGE' && !current.uploadId) {
        uploadFile = await optimizeListingImage(current.file);
        this.patchItem(localId, {
          file: uploadFile,
          filename: uploadFile.name,
          mimeType: uploadFile.type || current.mimeType,
          fileSize: uploadFile.size,
        });
      }

      const sha256 = await computeFileSha256(uploadFile, controller.signal);
      if (controller.signal.aborted || this.disposed) return;

      // Bước 2: Đảm bảo có UploadSession và gọi init-upload (lũy đẳng theo requestId)
      const sessionId = await this.ensureSession(controller.signal);
      const latest = this.findItem(localId);
      if (!latest) return;

      const initRes = await mediaUploadApi.initUpload(
        {
          sessionId,
          requestId: latest.requestId,
          filename: latest.filename,
          mimeType: latest.mimeType,
          fileSize: latest.fileSize,
          sourceSha256: sha256,
          chatAttachmentId: latest.chatAttachmentId,
        },
        controller.signal,
      );

      this.patchItem(localId, {
        uploadId: initRes.uploadId,
        mediaAssetId: initRes.mediaAssetId,
        chatAttachmentId: initRes.chatAttachmentId,
      });

      // Nếu retry gặp bản ghi đã PROCESSING hoặc READY rồi thì chuyển thẳng sang theo dõi trạng thái
      if (initRes.status === 'READY') {
        this.patchItem(localId, { stage: 'READY', progress: 1 });
        return;
      }

      if (initRes.status === 'PENDING_UPLOAD') {
        // Bước 3: Xin POST Policy hoặc thông số multipart và tải thẳng lên MinIO
        const credentials = await mediaUploadApi.getCredentials(initRes.uploadId, controller.signal);
        this.patchItem(localId, { stage: 'UPLOADING', progress: 0 });

        await directUploadClient.upload(uploadFile, initRes.uploadId, credentials, controller.signal, (fraction) => {
          this.patchItem(localId, { progress: fraction });
        });

        // Bước 4: Gọi confirm (202 Accepted) để backend tạo job + outbox
        this.patchItem(localId, { stage: 'CONFIRMING', progress: 1 });
        await mediaUploadApi.confirmUpload(initRes.uploadId, controller.signal);
      }

      // Bước 5: Chờ worker kiểm dịch & chuyển mã hoàn tất (READY)
      this.patchItem(localId, { stage: 'PROCESSING', progress: 1 });
      const timeoutMs = latest.kind === 'VIDEO' ? VIDEO_POLL_TIMEOUT_MS : LIGHT_POLL_TIMEOUT_MS;
      const deadline = Date.now() + timeoutMs;

      while (!controller.signal.aborted && !this.disposed) {
        const statusRes = await mediaUploadApi.getStatus(initRes.uploadId, controller.signal);
        if (statusRes.status === 'READY') {
          this.patchItem(localId, {
            stage: 'READY',
            mediaAssetId: statusRes.mediaAssetId,
            chatAttachmentId: statusRes.chatAttachmentId,
            errorMessage: null,
            retryable: false,
          });
          return;
        }
        if (statusRes.status === 'REJECTED') {
          this.patchItem(localId, {
            stage: 'REJECTED',
            errorMessage: formatMediaError(statusRes.errorCode),
            retryable: false,
          });
          return;
        }
        if (statusRes.status === 'FAILED' || statusRes.status === 'CANCELLED' || statusRes.status === 'EXPIRED') {
          this.patchItem(localId, {
            stage: statusRes.status === 'CANCELLED' ? 'CANCELLED' : 'FAILED',
            errorMessage: formatMediaError(statusRes.errorCode),
            retryable: statusRes.status === 'FAILED',
          });
          return;
        }
        if (Date.now() > deadline) {
          this.patchItem(localId, {
            stage: 'FAILED',
            errorMessage: 'Quá thời gian chờ xử lý tệp. Vui lòng thử lại.',
            retryable: true,
          });
          return;
        }
        await pause(POLL_INTERVAL_MS, controller.signal);
      }
    } catch (err: unknown) {
      if (controller.signal.aborted || this.disposed) return;
      const reason = extractServerReason(err);
      const isPolicyReject = reason === 'ACTIVE_CONTENT_NOT_ALLOWED'
        || reason === 'UNSUPPORTED_FILE_TYPE'
        || reason === 'FILE_TOO_LARGE'
        || reason === 'CONTENT_REJECTED';

      this.patchItem(localId, {
        stage: isPolicyReject ? 'REJECTED' : 'FAILED',
        errorMessage: reason ? formatMediaError(reason) : 'Mất kết nối khi tải lên. Nhấn Thử lại để tiếp tục.',
        retryable: !isPolicyReject,
      });
    } finally {
      this.controllers.delete(localId);
    }
  }

  private findItem(localId: string): MediaUploadItem | undefined {
    return this.items.find((x) => x.localId === localId);
  }

  private patchItem(localId: string, patch: Partial<MediaUploadItem>): void {
    let changed = false;
    this.items = this.items.map((item) => {
      if (item.localId !== localId) return item;
      changed = true;
      return { ...item, ...patch };
    });
    if (changed) this.emit();
  }

  private emit(): void {
    const snapshot = this.items;
    for (const listener of this.listeners) {
      listener(snapshot);
    }
  }
}

function extractServerReason(err: unknown): string | null {
  const data = (err as { response?: { data?: { errors?: { reason?: string } } } })?.response?.data;
  return data?.errors?.reason ?? null;
}

function pause(ms: number, signal: AbortSignal): Promise<void> {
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
