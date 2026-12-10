import { chatAttachmentApi, MAX_FILE_BYTES, sha256, type ChatAttachment } from '../../api/chatAttachmentApi';
import { mediaUploadApi } from '../../api/mediaUploadApi';
import { validateMediaFile } from '../../types/media.types';
import { computeFileSha256 } from '../media/mediaCrypto';
import { directUploadClient } from '../media/DirectUploadClient';
import { useAuthStore } from '../../stores/authStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { useFileTransferStore, type FileTask } from '../../stores/fileTransferStore';
import { chatOutboxService } from './ChatOutboxService';
import { peerRuntime } from './PeerRuntime';
import { chatFileCache } from './ChatFileCache';

export function isChatMediaPipelineEnabled(): boolean {
  return (import.meta as unknown as { env?: Record<string, string | undefined> }).env?.VITE_MEDIA_PIPELINE_ENABLED === 'true';
}

/** App-scoped upload/download lifecycle; closing a chat window does not stop transfers. */
export class ChatFileService {
  private lifecycle?: AbortController;
  private account?: string;
  private version = -1;
  private readonly uploads = new Map<string, AbortController>();

  start(account: string, version: number): () => void {
    this.stop(); this.account = account; this.version = version;
    const lifecycle = new AbortController(); this.lifecycle = lifecycle;
    return () => { if (this.lifecycle === lifecycle) this.stop(); };
  }
  stop(): void {
    this.lifecycle?.abort(); this.lifecycle = undefined;
    for (const controller of this.uploads.values()) controller.abort();
    this.uploads.clear(); chatFileCache.clear(); useFileTransferStore.getState().clear();
  }
  async send(conversationId: string, file: File): Promise<void> {
    if (!this.current() || !useChatRuntimeStore.getState().attachments || this.uploads.size >= 2) throw new Error('FILE_UNAVAILABLE');
    const useNewPipeline = isChatMediaPipelineEnabled();
    if (useNewPipeline) {
      const check = validateMediaFile(file);
      if (!check.ok) throw new Error('FILE_INVALID');
    } else if (file.size > MAX_FILE_BYTES) {
      throw new Error('FILE_TOO_LARGE');
    }
    const id = crypto.randomUUID(), controller = new AbortController();
    const lifecycle = this.lifecycle!;
    const abort = () => controller.abort(); lifecycle.signal.addEventListener('abort', abort, { once: true });
    this.uploads.set(id, controller);
    let task: FileTask = { id, conversationId, filename: file.name, sizeBytes: file.size,
      direction: 'upload', stage: 'HASHING', progress: 0 };
    let reserved = false, queued = false;
    let pipelineUploadId: string | null = null;
    const current = () => this.lifecycle === lifecycle && this.current() && !controller.signal.aborted;
    const update = (patch: Partial<FileTask>) => {
      if (current()) { task = { ...task, ...patch }; useFileTransferStore.getState().update(task); }
    };
    update({});
    try {
      // Tính SHA-256 theo chunk để giữ nguyên byte gốc cho chat/P2P mà không load 100 MiB vào RAM
      const digest = useNewPipeline
        ? await computeFileSha256(file, controller.signal)
        : await sha256(await file.arrayBuffer());
      if (!current()) return;

      let metadata: ChatAttachment;
      if (useNewPipeline) {
        // Luồng Direct Upload mới: tạo session chat -> init-upload -> upload thẳng MinIO -> confirm -> chờ READY
        const check = validateMediaFile(file);
        const declaredMime = check.ok ? check.mimeType : 'application/octet-stream';
        const session = await mediaUploadApi.createChatSession(conversationId, controller.signal);
        const initRes = await mediaUploadApi.initUpload({
          sessionId: session.id,
          requestId: crypto.randomUUID(),
          filename: file.name,
          mimeType: declaredMime,
          fileSize: file.size,
          sourceSha256: digest,
          chatAttachmentId: id,
        }, controller.signal);
        pipelineUploadId = initRes.uploadId;
        reserved = true;

        update({ filename: initRes.filename, stage: 'UPLOADING', progress: 0 });
        const creds = await mediaUploadApi.getCredentials(initRes.uploadId, controller.signal);
        await directUploadClient.upload(file, initRes.uploadId, creds, controller.signal, progress => update({ progress }));
        await mediaUploadApi.confirmUpload(initRes.uploadId, controller.signal);

        update({ stage: 'SCANNING', progress: 1 });
        const deadline = performance.now() + (initRes.mediaType === 'VIDEO' ? 900_000 : 180_000);
        while (current()) {
          const st = await mediaUploadApi.getStatus(initRes.uploadId, controller.signal);
          if (st.status === 'READY') break;
          if (st.status === 'REJECTED' || st.status === 'CANCELLED' || st.status === 'FAILED') throw new Error('FILE_REJECTED');
          if (performance.now() > deadline) throw new Error('FILE_SCAN_TIMEOUT');
          await this.pause(1500, controller.signal);
        }
        if (!current()) return;
        metadata = await chatAttachmentApi.get(id, controller.signal);
      } else {
        // Luồng chat attachment cũ khi chưa bật cờ VITE_MEDIA_PIPELINE_ENABLED
        const allowed = ['application/pdf', 'text/plain', 'image/png', 'image/jpeg', 'image/webp'];
        metadata = await chatAttachmentApi.create(conversationId, { id, filename: file.name,
          contentType: allowed.includes(file.type) ? file.type : 'application/octet-stream', sizeBytes: file.size, sha256: digest }, controller.signal);
        reserved = true; update({ filename: metadata.filename, stage: 'UPLOADING', attachment: metadata });
        try {
          metadata = await chatAttachmentApi.upload(id, file, controller.signal, progress => update({ progress }));
        } catch (error) {
          if (!current()) throw error;
          metadata = await chatAttachmentApi.get(id, controller.signal);
          if (metadata.state === 'PENDING_UPLOAD' || metadata.state === 'REJECTED') throw error;
        }
        update({ stage: 'SCANNING', progress: 1 });
        const deadline = performance.now() + 180000;
        while (current() && metadata.state !== 'AVAILABLE') {
          if (metadata.state === 'REJECTED' || metadata.state === 'CANCELLED') throw new Error('FILE_REJECTED');
          if (performance.now() > deadline) throw new Error('FILE_SCAN_TIMEOUT');
          await this.pause(1500, controller.signal);
          metadata = await chatAttachmentApi.get(id, controller.signal);
        }
      }
      if (!current()) return;
      if (metadata.conversationId !== conversationId || metadata.ownerId !== this.account
        || metadata.sha256 !== digest || metadata.sizeBytes !== file.size) throw new Error('FILE_IDENTITY_MISMATCH');
      const result = await chatOutboxService.sendAttachment(conversationId, metadata);
      if (!result.ok) throw new Error(result.code);
      queued = true; update({ stage: 'QUEUED', progress: 1, attachment: metadata });
      if (current()) peerRuntime.offerFile(file, metadata);
    } catch (error) {
      if (current()) update({ stage: 'FAILED', error: error instanceof Error && error.message === 'FILE_REJECTED'
        ? 'File không vượt qua kiểm tra an toàn.' : 'Chưa gửi được file. Hãy thử lại sau.' });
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
  cancel(id: string): void {
    const upload = this.uploads.get(id);
    if (upload) {
      upload.abort();
      const task = useFileTransferStore.getState().tasks[id];
      if (task) useFileTransferStore.getState().update({ ...task, stage: 'CANCELLED' });
    }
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
      if (data.byteLength !== metadata.sizeBytes || await sha256(data) !== metadata.sha256) throw new Error('FILE_HASH_MISMATCH');
    }
    if (this.lifecycle !== lifecycle || !this.current() || signal.aborted) throw new Error('SESSION_CHANGED');
    return { attachment: metadata, bytes: data };
  }
  private current(): boolean {
    const auth = useAuthStore.getState();
    return Boolean(this.lifecycle && !this.lifecycle.signal.aborted && auth.isAuthenticated
      && auth.user?.id === this.account && auth.sessionVersion === this.version);
  }
  private pause(ms: number, signal: AbortSignal): Promise<void> {
    return new Promise((resolve, reject) => {
      if (signal.aborted) { reject(new Error('ABORTED')); return; }
      const abort = () => { clearTimeout(timer); reject(new Error('ABORTED')); };
      const timer = setTimeout(() => { signal.removeEventListener('abort', abort); resolve(); }, ms);
      signal.addEventListener('abort', abort, { once: true });
    });
  }
}
export const chatFileService = new ChatFileService();
