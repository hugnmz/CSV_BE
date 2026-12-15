import { mediaUploadApi } from '../../api/mediaUploadApi';
import {
  formatMediaError,
  MAX_LISTING_MEDIA_COUNT,
  validateMediaFile,
  type InitMediaUploadRequest,
  type MediaUploadItem,
  type MediaUploadStatusResponse,
  type UploadCredentialsResponse,
  type UploadPurpose,
} from '../../types/media.types';
import { optimizeListingImage } from './mediaCrypto';
import { directUploadClient } from './DirectUploadClient';
import { mediaStatusBus } from './mediaStatusBus';

const HEARTBEAT_INTERVAL_MS = 60_000;
const FALLBACK_VIDEO_POLL_MS = 5_000;
const VIDEO_POLL_TIMEOUT_MS = 15 * 60_000;
const MAX_CONCURRENT_UPLOADS = 4;

type Listener = (items: MediaUploadItem[]) => void;

/**
 * Bộ quản lý phiên upload gắn với vòng đời 1 form soạn thảo (bài đăng, avatar hoặc chat):
 * - Không tính SHA-256 trên trình duyệt (đối soát bằng size + ETag trên S3/MinIO).
 * - Batch init-uploads + nhúng sẵn POST Policy credentials (1 HTTP call cho tối đa 15 tệp).
 * - Giới hạn tối đa 4 tệp tải song song để trình duyệt luôn mượt.
 * - IMAGE & FILE hoàn tất READY ngay trong lệnh confirm (0 polling); VIDEO nhận trạng thái qua STOMP (fallback poll 5s).
 */
export class MediaUploadManager {
  private readonly purpose: UploadPurpose;
  private readonly conversationId?: string;
  private readonly listeners = new Set<Listener>();
  private readonly controllers = new Map<string, AbortController>();

  private sessionId: string | null = null;
  private sessionPromise: Promise<string> | null = null;
  private heartbeatTimer: ReturnType<typeof setInterval> | null = null;
  private visibilityHandler: (() => void) | null = null;
  private disposed = false;
  private items: MediaUploadItem[] = [];

  // Hàng đợi giới hạn tối đa MAX_CONCURRENT_UPLOADS lượt truyền lên S3 song song
  private activeUploads = 0;
  private readonly uploadQueue: Array<() => void> = [];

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

  addFiles(files: FileList | File[]): string[] {
    if (this.disposed) return [];
    const errors: string[] = [];
    const list = Array.from(files);
    const addedIds: string[] = [];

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
      addedIds.push(localId);
    }

    if (addedIds.length > 0) {
      this.emit();
      void this.runBatchUpload(addedIds);
    }

    return errors;
  }

  retryItem(localId: string): void {
    const item = this.items.find((x) => x.localId === localId);
    if (!item || !item.retryable || this.disposed) return;
    this.patchItem(localId, { stage: 'PREPARING', errorMessage: null, retryable: false });
    void this.runSingleUpload(localId, null);
  }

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

  dispose(submittedSuccessfully: boolean): void {
    if (this.disposed) return;
    this.disposed = true;

    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }
    if (this.visibilityHandler && typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', this.visibilityHandler);
      this.visibilityHandler = null;
    }

    for (const controller of this.controllers.values()) {
      controller.abort();
    }
    this.controllers.clear();
    this.uploadQueue.length = 0;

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

  private async runBatchUpload(localIds: string[]): Promise<void> {
    const batchController = new AbortController();
    for (const id of localIds) {
      this.controllers.set(id, batchController);
    }

    try {
      // 1. Tiền nén nhẹ các ảnh quá lớn (> 1920px hoặc > 1.5 MiB) tuần tự nhẹ trên OffscreenCanvas
      const preparedIds: string[] = [];
      for (const localId of localIds) {
        if (this.disposed) return;
        const current = this.findItem(localId);
        if (!current) continue;

        if (current.kind === 'IMAGE' && !current.uploadId) {
          const optimized = await optimizeListingImage(current.file);
          this.patchItem(localId, {
            file: optimized,
            filename: optimized.name,
            mimeType: optimized.type || current.mimeType,
            fileSize: optimized.size,
          });
        }
        preparedIds.push(localId);
      }

      if (preparedIds.length === 0 || this.disposed) return;

      // 2. Tạo/lấy session và gọi 1 API batch init-uploads trả về luôn POST credentials
      const sessionId = await this.ensureSession(batchController.signal);
      const payloads: InitMediaUploadRequest[] = [];
      const activeIds: string[] = [];
      for (const localId of preparedIds) {
        const item = this.findItem(localId);
        if (!item) continue;
        activeIds.push(localId);
        payloads.push({
          sessionId,
          requestId: item.requestId,
          filename: item.filename,
          mimeType: item.mimeType,
          fileSize: item.fileSize,
          chatAttachmentId: item.chatAttachmentId,
        });
      }

      if (payloads.length === 0 || this.disposed) return;

      const initResults = payloads.length === 1
        ? [await mediaUploadApi.initUpload(payloads[0], batchController.signal)]
        : await mediaUploadApi.initUploadsBatch(payloads, batchController.signal);

      // 3. Đưa từng tệp vào hàng đợi tải lên giới hạn 4 tệp song song
      for (let i = 0; i < activeIds.length; i++) {
        const localId = activeIds[i];
        const initRes = initResults[i];
        if (!initRes) continue;
        void this.runSingleUpload(localId, initRes);
      }
    } catch (err: unknown) {
      if (batchController.signal.aborted || this.disposed) return;
      for (const localId of localIds) {
        if (this.findItem(localId)?.stage === 'PREPARING') {
          this.applyError(localId, err);
        }
      }
    }
  }

  private async runSingleUpload(
    localId: string,
    preInit: MediaUploadStatusResponse | null,
  ): Promise<void> {
    const controller = new AbortController();
    this.controllers.set(localId, controller);

    try {
      await this.acquireSlot(controller.signal);
      try {
        const current = this.findItem(localId);
        if (!current || this.disposed) return;

        let initRes = preInit;
        if (!initRes) {
          let uploadFile = current.file;
          if (current.kind === 'IMAGE' && !current.uploadId) {
            uploadFile = await optimizeListingImage(current.file);
            this.patchItem(localId, {
              file: uploadFile,
              filename: uploadFile.name,
              mimeType: uploadFile.type || current.mimeType,
              fileSize: uploadFile.size,
            });
          }
          const sessionId = await this.ensureSession(controller.signal);
          const latest = this.findItem(localId);
          if (!latest) return;
          initRes = await mediaUploadApi.initUpload(
            {
              sessionId,
              requestId: latest.requestId,
              filename: latest.filename,
              mimeType: latest.mimeType,
              fileSize: latest.fileSize,
              chatAttachmentId: latest.chatAttachmentId,
            },
            controller.signal,
          );
        }

        this.patchItem(localId, {
          uploadId: initRes.uploadId,
          mediaAssetId: initRes.mediaAssetId,
          chatAttachmentId: initRes.chatAttachmentId,
        });

        if (initRes.status === 'READY') {
          this.patchItem(localId, { stage: 'READY', progress: 1 });
          return;
        }

        let confirmRes: MediaUploadStatusResponse | null = null;
        if (initRes.status === 'PENDING_UPLOAD') {
          const uploadFile = this.findItem(localId)?.file;
          if (!uploadFile) return;

          const credentials: UploadCredentialsResponse =
            initRes.credentials ?? (await mediaUploadApi.getCredentials(initRes.uploadId, controller.signal));

          this.patchItem(localId, { stage: 'UPLOADING', progress: 0 });
          await directUploadClient.upload(uploadFile, initRes.uploadId, credentials, controller.signal, (fraction) => {
            this.patchItem(localId, { progress: fraction });
          });

          // Confirm: IMAGE & FILE xử lý đồng bộ trả về READY ngay; tự retry nhẹ nếu 503 Semaphore bận
          this.patchItem(localId, { stage: 'CONFIRMING', progress: 1 });
          confirmRes = await this.confirmWithRetry(initRes.uploadId, controller.signal);
        }

        if (confirmRes?.status === 'READY') {
          this.patchItem(localId, {
            stage: 'READY',
            mediaAssetId: confirmRes.mediaAssetId,
            chatAttachmentId: confirmRes.chatAttachmentId,
            errorMessage: null,
            retryable: false,
          });
          return;
        }

        // Chỉ VIDEO mới vào trạng thái PROCESSING: nhận qua STOMP /user/queue/media-status + fallback poll 5s
        this.patchItem(localId, { stage: 'PROCESSING', progress: 1 });
        await this.waitForVideoReady(localId, initRes.uploadId, controller.signal);
      } finally {
        this.releaseSlot();
      }
    } catch (err: unknown) {
      if (controller.signal.aborted || this.disposed) return;
      this.applyError(localId, err);
    } finally {
      if (this.controllers.get(localId) === controller) {
        this.controllers.delete(localId);
      }
    }
  }

  private async confirmWithRetry(uploadId: string, signal: AbortSignal): Promise<MediaUploadStatusResponse> {
    const backoffMs = [500, 1200];
    for (let attempt = 0; ; attempt++) {
      try {
        return await mediaUploadApi.confirmUpload(uploadId, signal);
      } catch (err: unknown) {
        const status = (err as { response?: { status?: number } })?.response?.status;
        if (status === 503 && attempt < backoffMs.length && !signal.aborted) {
          await pause(backoffMs[attempt], signal);
          continue;
        }
        throw err;
      }
    }
  }

  private async waitForVideoReady(localId: string, uploadId: string, signal: AbortSignal): Promise<void> {
    const deadline = Date.now() + VIDEO_POLL_TIMEOUT_MS;
    let resolvedEvent: { status: string; mediaAssetId: string | null; chatAttachmentId: string | null; errorCode: string | null } | null = null;
    let wakeUp: (() => void) | null = null;

    const unsubscribe = mediaStatusBus.subscribe(uploadId, (event) => {
      resolvedEvent = event;
      wakeUp?.();
    });

    try {
      while (!signal.aborted && !this.disposed) {
        const current = resolvedEvent ?? (await mediaUploadApi.getStatus(uploadId, signal));
        if (current.status === 'READY') {
          this.patchItem(localId, {
            stage: 'READY',
            mediaAssetId: current.mediaAssetId,
            chatAttachmentId: current.chatAttachmentId,
            errorMessage: null,
            retryable: false,
          });
          return;
        }
        if (current.status === 'REJECTED') {
          this.patchItem(localId, {
            stage: 'REJECTED',
            errorMessage: formatMediaError(current.errorCode),
            retryable: false,
          });
          return;
        }
        if (current.status === 'FAILED' || current.status === 'CANCELLED' || current.status === 'EXPIRED') {
          this.patchItem(localId, {
            stage: current.status === 'CANCELLED' ? 'CANCELLED' : 'FAILED',
            errorMessage: formatMediaError(current.errorCode),
            retryable: current.status === 'FAILED',
          });
          return;
        }
        if (Date.now() > deadline) {
          this.patchItem(localId, {
            stage: 'FAILED',
            errorMessage: 'Quá thời gian chờ xử lý video. Vui lòng thử lại.',
            retryable: true,
          });
          return;
        }

        // Chờ STOMP push hoặc fallback poll sau 5 giây
        await new Promise<void>((resolve, reject) => {
          if (signal.aborted) {
            reject(new DOMException('Aborted', 'AbortError'));
            return;
          }
          const done = () => {
            clearTimeout(timer);
            signal.removeEventListener('abort', onAbort);
            wakeUp = null;
            resolve();
          };
          const onAbort = () => {
            clearTimeout(timer);
            wakeUp = null;
            reject(new DOMException('Aborted', 'AbortError'));
          };
          wakeUp = done;
          const timer = setTimeout(done, FALLBACK_VIDEO_POLL_MS);
          signal.addEventListener('abort', onAbort, { once: true });
        });
      }
    } finally {
      unsubscribe();
    }
  }

  private acquireSlot(signal: AbortSignal): Promise<void> {
    if (this.activeUploads < MAX_CONCURRENT_UPLOADS) {
      this.activeUploads++;
      return Promise.resolve();
    }
    return new Promise<void>((resolve, reject) => {
      if (signal.aborted) {
        reject(new DOMException('Aborted', 'AbortError'));
        return;
      }
      const grant = () => {
        signal.removeEventListener('abort', onAbort);
        this.activeUploads++;
        resolve();
      };
      const onAbort = () => {
        const idx = this.uploadQueue.indexOf(grant);
        if (idx >= 0) this.uploadQueue.splice(idx, 1);
        reject(new DOMException('Aborted', 'AbortError'));
      };
      signal.addEventListener('abort', onAbort, { once: true });
      this.uploadQueue.push(grant);
    });
  }

  private releaseSlot(): void {
    this.activeUploads = Math.max(0, this.activeUploads - 1);
    const next = this.uploadQueue.shift();
    if (next) next();
  }

  private applyError(localId: string, err: unknown): void {
    console.error('[MediaUpload] upload failed for item', localId, err);
    const reason = extractServerReason(err);
    const isPolicyReject = reason === 'ACTIVE_CONTENT_NOT_ALLOWED'
      || reason === 'UNSUPPORTED_FILE_TYPE'
      || reason === 'FILE_TOO_LARGE'
      || reason === 'CONTENT_REJECTED'
      || reason === 'IMAGE_PIXELS_EXCEEDED'
      || reason === 'CORRUPT_IMAGE'
      || reason === 'MIME_MISMATCH';

    this.patchItem(localId, {
      stage: isPolicyReject ? 'REJECTED' : 'FAILED',
      errorMessage: reason ? formatMediaError(reason) : 'Mất kết nối khi tải lên. Nhấn Thử lại để tiếp tục.',
      retryable: !isPolicyReject,
    });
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
    const sendHeartbeat = () => {
      if (this.disposed) return;
      void mediaUploadApi.heartbeatSession(sessionId).catch(() => undefined);
    };
    this.heartbeatTimer = setInterval(sendHeartbeat, HEARTBEAT_INTERVAL_MS);
    if (typeof document !== 'undefined' && !this.visibilityHandler) {
      this.visibilityHandler = () => {
        if (document.visibilityState === 'visible') {
          sendHeartbeat();
        }
      };
      document.addEventListener('visibilitychange', this.visibilityHandler);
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
