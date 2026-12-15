import { chatAttachmentApi, MAX_FILE_BYTES, sha256, type ChatAttachment } from '../../api/chatAttachmentApi';
import { mediaUploadApi } from '../../api/mediaUploadApi';
import { validateMediaFile, type UploadKind } from '../../types/media.types';
import { optimizeListingImage } from '../media/mediaCrypto';
import { directUploadClient } from '../media/DirectUploadClient';
import { mediaStatusBus } from '../media/mediaStatusBus';
import { useAuthStore } from '../../stores/authStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { useFileTransferStore, type FileTask } from '../../stores/fileTransferStore';
import { chatOutboxService } from './ChatOutboxService';
import { peerRuntime } from './PeerRuntime';
import { chatFileCache } from './ChatFileCache';

const FALLBACK_VIDEO_POLL_MS = 5_000;
const VIDEO_TIMEOUT_MS = 15 * 60_000;

export function isChatMediaPipelineEnabled(): boolean {
  return (import.meta as unknown as { env?: Record<string, string | undefined> }).env?.VITE_MEDIA_PIPELINE_ENABLED === 'true';
}

/** App-scoped upload/download lifecycle; closing a chat window does not stop transfers. */
export class ChatFileService {
  private lifecycle?: AbortController;
  private account?: string;
  private version = -1;
  private readonly uploads = new Map<string, AbortController>();
  private readonly chatSessions = new Map<string, { id: string; expiresAtMs: number }>();
  private readonly previewUrls = new Map<string, string>();

  start(account: string, version: number): () => void {
    this.stop();
    this.account = account;
    this.version = version;
    const lifecycle = new AbortController();
    this.lifecycle = lifecycle;
    return () => {
      if (this.lifecycle === lifecycle) this.stop();
    };
  }

  stop(): void {
    this.lifecycle?.abort();
    this.lifecycle = undefined;
    for (const controller of this.uploads.values()) controller.abort();
    this.uploads.clear();
    this.chatSessions.clear();
    for (const url of this.previewUrls.values()) {
      URL.revokeObjectURL(url);
    }
    this.previewUrls.clear();
    chatFileCache.clear();
    useFileTransferStore.getState().clear();
  }

  getCachedPreviewUrl(attachmentId: string): string | null {
    return this.previewUrls.get(attachmentId) ?? null;
  }

  async send(conversationId: string, file: File): Promise<void> {
    if (!this.current() || !useChatRuntimeStore.getState().attachments) throw new Error('FILE_UNAVAILABLE');
    const useNewPipeline = isChatMediaPipelineEnabled();
    let mediaKind: UploadKind = 'FILE';
    let declaredMime = file.type || 'application/octet-stream';

    if (useNewPipeline) {
      const check = validateMediaFile(file);
      if (!check.ok) throw new Error('FILE_INVALID');
      mediaKind = check.kind;
      declaredMime = check.mimeType;
    } else if (file.size > MAX_FILE_BYTES) {
      throw new Error('FILE_TOO_LARGE');
    }

    const id = crypto.randomUUID();
    const controller = new AbortController();
    const lifecycle = this.lifecycle!;
    const abort = () => controller.abort();
    lifecycle.signal.addEventListener('abort', abort, { once: true });
    this.uploads.set(id, controller);

    const previewUrl =
      mediaKind === 'IMAGE' || mediaKind === 'VIDEO' ? URL.createObjectURL(file) : null;
    if (previewUrl) {
      this.previewUrls.set(id, previewUrl);
    }

    let task: FileTask = {
      id,
      conversationId,
      filename: file.name,
      sizeBytes: file.size,
      direction: 'upload',
      stage: useNewPipeline ? 'UPLOADING' : 'HASHING',
      progress: 0,
      mediaKind,
      previewUrl,
      file,
    };
    let reserved = false;
    let queued = false;
    let pipelineUploadId: string | null = null;
    const current = () => this.lifecycle === lifecycle && this.current() && !controller.signal.aborted;
    const update = (patch: Partial<FileTask>) => {
      if (current()) {
        task = { ...task, ...patch };
        useFileTransferStore.getState().update(task);
      }
    };
    update({});

    try {
      let metadata: ChatAttachment;
      if (useNewPipeline) {
        // Không tính SHA-256 trên trình duyệt; tiền nén nhẹ ảnh quá lớn (> 1920px hoặc > 1.5 MiB)
        const uploadFile = mediaKind === 'IMAGE' ? await optimizeListingImage(file) : file;
        if (!current()) return;

        const sessionId = await this.ensureChatSession(conversationId, controller.signal);
        const initRes = await mediaUploadApi.initUpload(
          {
            sessionId,
            requestId: crypto.randomUUID(),
            filename: uploadFile.name,
            mimeType: uploadFile.type || declaredMime,
            fileSize: uploadFile.size,
            chatAttachmentId: id,
          },
          controller.signal,
        );
        pipelineUploadId = initRes.uploadId;
        reserved = true;

        update({ filename: initRes.filename, sizeBytes: uploadFile.size, stage: 'UPLOADING', progress: 0 });
        const creds = initRes.credentials ?? (await mediaUploadApi.getCredentials(initRes.uploadId, controller.signal));
        await directUploadClient.upload(uploadFile, initRes.uploadId, creds, controller.signal, (progress) =>
          update({ progress }),
        );

        // Confirm: IMAGE & FILE trả READY ngay (0 polling); VIDEO đợi STOMP /user/queue/media-status
        update({ stage: 'SCANNING', progress: 1 });
        const confirmRes = await this.confirmWithRetry(initRes.uploadId, controller.signal);
        if (confirmRes.status === 'PROCESSING') {
          await this.waitForVideoStatus(initRes.uploadId, controller.signal, current);
        } else if (confirmRes.status !== 'READY') {
          throw new Error('FILE_REJECTED');
        }

        if (!current()) return;
        metadata = await chatAttachmentApi.get(id, controller.signal);
      } else {
        const digest = await sha256(await file.arrayBuffer());
        if (!current()) return;
        const allowed = ['application/pdf', 'text/plain', 'image/png', 'image/jpeg', 'image/webp'];
        metadata = await chatAttachmentApi.create(
          conversationId,
          {
            id,
            filename: file.name,
            contentType: allowed.includes(file.type) ? file.type : 'application/octet-stream',
            sizeBytes: file.size,
            sha256: digest,
          },
          controller.signal,
        );
        reserved = true;
        update({ filename: metadata.filename, stage: 'UPLOADING', attachment: metadata });
        try {
          metadata = await chatAttachmentApi.upload(id, file, controller.signal, (progress) => update({ progress }));
        } catch (error) {
          if (!current()) throw error;
          metadata = await chatAttachmentApi.get(id, controller.signal);
          if (metadata.state === 'PENDING_UPLOAD' || metadata.state === 'REJECTED') throw error;
        }
        update({ stage: 'SCANNING', progress: 1 });
        const deadline = performance.now() + 180_000;
        while (current() && metadata.state !== 'AVAILABLE') {
          if (metadata.state === 'REJECTED' || metadata.state === 'CANCELLED') throw new Error('FILE_REJECTED');
          if (performance.now() > deadline) throw new Error('FILE_SCAN_TIMEOUT');
          await this.pause(1500, controller.signal);
          metadata = await chatAttachmentApi.get(id, controller.signal);
        }
      }

      if (!current()) return;
      if (metadata.conversationId !== conversationId || metadata.ownerId !== this.account) {
        throw new Error('FILE_IDENTITY_MISMATCH');
      }

      const result = await chatOutboxService.sendAttachment(conversationId, metadata);
      if (!result.ok) throw new Error(result.code);
      queued = true;

      if (mediaKind === 'IMAGE' || mediaKind === 'VIDEO') {
        // Bỏ bong bóng optimistic vì tin nhắn thật đã vào luồng chat (giữ previewUrls để 0 chớp ảnh!)
        useFileTransferStore.getState().remove(id);
      } else {
        update({ stage: 'QUEUED', progress: 1, attachment: metadata });
      }
    } catch (error) {
      if (current()) {
        update({
          stage: 'FAILED',
          error:
            error instanceof Error && error.message === 'FILE_REJECTED'
              ? 'Tệp không vượt qua kiểm tra an toàn.'
              : 'Chưa gửi được tệp. Nhấn thử lại.',
        });
      }
    } finally {
      lifecycle.signal.removeEventListener('abort', abort);
      this.uploads.delete(id);
      if (reserved && !queued && this.lifecycle === lifecycle && this.current()) {
        if (pipelineUploadId) {
          void mediaUploadApi.cancelUpload(pipelineUploadId).catch(() => undefined);
        } else {
          void chatAttachmentApi.cancel(id).catch(() => undefined);
        }
      }
    }
  }

  retry(taskId: string): void {
    const task = useFileTransferStore.getState().tasks[taskId];
    if (!task?.file) return;
    const { conversationId, file } = task;
    useFileTransferStore.getState().remove(taskId);
    void this.send(conversationId, file);
  }

  cancel(id: string): void {
    const upload = this.uploads.get(id);
    if (upload) {
      upload.abort();
    }
    const preview = this.previewUrls.get(id);
    if (preview) {
      URL.revokeObjectURL(preview);
      this.previewUrls.delete(id);
    }
    useFileTransferStore.getState().remove(id);
    peerRuntime.cancelFile(id);
  }

  async download(id: string, signal: AbortSignal): Promise<{ attachment: ChatAttachment; bytes: ArrayBuffer }> {
    const lifecycle = this.lifecycle;
    if (!this.current() || !lifecycle) throw new Error('FILE_UNAVAILABLE');
    const metadata = await chatAttachmentApi.get(id, signal);
    if (metadata.state !== 'AVAILABLE') throw new Error('FILE_UNAVAILABLE');
    let data = chatFileCache.get(metadata);
    if (!data) {
      data = await chatAttachmentApi.download(id, signal);
      if (data.byteLength !== metadata.sizeBytes) throw new Error('FILE_HASH_MISMATCH');
      if (metadata.sha256 && (await sha256(data)) !== metadata.sha256) throw new Error('FILE_HASH_MISMATCH');
    }
    if (this.lifecycle !== lifecycle || !this.current() || signal.aborted) throw new Error('SESSION_CHANGED');
    chatFileCache.put(metadata, data);
    return { attachment: metadata, bytes: data };
  }

  private async ensureChatSession(conversationId: string, signal: AbortSignal): Promise<string> {
    const cached = this.chatSessions.get(conversationId);
    if (cached && cached.expiresAtMs - Date.now() > 60_000) {
      return cached.id;
    }
    const session = await mediaUploadApi.createChatSession(conversationId, signal);
    const expiresAtMs = Date.parse(session.expiresAt) || Date.now() + 9 * 60_000;
    this.chatSessions.set(conversationId, { id: session.id, expiresAtMs });
    return session.id;
  }

  private async confirmWithRetry(uploadId: string, signal: AbortSignal) {
    const backoff = [500, 1200];
    for (let attempt = 0; ; attempt++) {
      try {
        return await mediaUploadApi.confirmUpload(uploadId, signal);
      } catch (err: unknown) {
        const status = (err as { response?: { status?: number } })?.response?.status;
        if (status === 503 && attempt < backoff.length && !signal.aborted) {
          await this.pause(backoff[attempt], signal);
          continue;
        }
        throw err;
      }
    }
  }

  private async waitForVideoStatus(
    uploadId: string,
    signal: AbortSignal,
    isCurrent: () => boolean,
  ): Promise<void> {
    const deadline = performance.now() + VIDEO_TIMEOUT_MS;
    let pushedStatus: string | null = null;
    let wakeUp: (() => void) | null = null;

    const unsubscribe = mediaStatusBus.subscribe(uploadId, (event) => {
      pushedStatus = event.status;
      wakeUp?.();
    });

    try {
      while (isCurrent()) {
        const status = pushedStatus ?? (await mediaUploadApi.getStatus(uploadId, signal)).status;
        if (status === 'READY') return;
        if (status === 'REJECTED' || status === 'CANCELLED' || status === 'FAILED') {
          throw new Error('FILE_REJECTED');
        }
        if (performance.now() > deadline) {
          throw new Error('FILE_SCAN_TIMEOUT');
        }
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

  private current(): boolean {
    const auth = useAuthStore.getState();
    return auth.isAuthenticated && auth.user?.id === this.account && auth.sessionVersion === this.version;
  }

  private pause(ms: number, signal: AbortSignal): Promise<void> {
    return new Promise((resolve, reject) => {
      const abort = () => {
        clearTimeout(timer);
        reject(new Error('ABORTED'));
      };
      const timer = setTimeout(() => {
        signal.removeEventListener('abort', abort);
        resolve();
      }, ms);
      signal.addEventListener('abort', abort, { once: true });
    });
  }
}

export const chatFileService = new ChatFileService();
