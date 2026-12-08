import { chatAttachmentApi, sha256, type ChatAttachment } from '../../api/chatAttachmentApi';
import { useFileTransferStore, type FileStage } from '../../stores/fileTransferStore';
import type { Link } from './peerProtocol';
import { chatFileCache } from './ChatFileCache';
import { decodeFileChunk, encodeFileChunk, FILE_CHUNK_BYTES } from './fileProtocol';
import { isUuid } from './chatValidation';

export interface FileEndpoint {
  link: () => Link;
  live: () => boolean;
  control: (frame: object) => void;
  binary: (frame: ArrayBuffer) => void;
  buffered: () => number;
  maximum: () => number;
}
interface Transfer {
  id: string; endpoint: FileEndpoint; direction: 'send' | 'receive';
  stage: FileStage; metadata?: ChatAttachment; file?: File; buffer?: Uint8Array<ArrayBuffer>;
  offset: number; finish: boolean; touched: number; controller: AbortController;
}
interface Dependencies {
  get: typeof chatAttachmentApi.get;
  hash: typeof sha256;
  cache: typeof chatFileCache;
  update: ReturnType<typeof useFileTransferStore.getState>['update'];
  pause?: (milliseconds: number, signal: AbortSignal) => Promise<void>;
}

/** Two transfers per owner, ordered chunks, bounded memory, explicit acceptance and no false resume ACKs. */
export class FileTransferManager {
  private readonly transfers = new Map<string, Transfer>();
  private readonly dependencies: Dependencies;
  private readonly timer: ReturnType<typeof setInterval>;
  private closed = false;
  constructor(dependencies: Partial<Dependencies> = {}) {
    this.dependencies = { get: chatAttachmentApi.get, hash: sha256, cache: chatFileCache,
      update: task => useFileTransferStore.getState().update(task), ...dependencies };
    this.timer = setInterval(() => {
      for (const transfer of this.transfers.values()) {
        if (!transfer.endpoint.live() || performance.now() - transfer.touched > 60000) this.cancel(transfer.id);
      }
    }, 1000);
  }

  offer(endpoint: FileEndpoint, file: File, metadata: ChatAttachment): boolean {
    if (this.closed || !endpoint.live() || this.transfers.size >= 2 || this.transfers.has(metadata.id)
      || metadata.state !== 'AVAILABLE' || file.size !== metadata.sizeBytes
      || metadata.conversationId !== endpoint.link().conversationId) return false;
    const transfer: Transfer = { id: metadata.id, endpoint, direction: 'send', stage: 'WAITING',
      metadata, file, offset: 0, finish: false, touched: performance.now(), controller: new AbortController() };
    this.transfers.set(transfer.id, transfer);
    try { this.send(transfer, 'FILE_OFFER'); this.state(transfer); return true; }
    catch { this.finish(transfer, 'FAILED'); return false; }
  }

  async control(endpoint: FileEndpoint, frame: Record<string, unknown>): Promise<void> {
    if (this.closed || !endpoint.live() || !isUuid(frame.transferId)) return;
    const link = endpoint.link();
    if (frame.version !== 1 || frame.linkId !== link.id || frame.conversationId !== link.conversationId
      || frame.generation !== link.generation || frame.policyVersion !== link.policyVersion) throw new Error('STALE_FILE_FRAME');
    const id = frame.transferId;
    if (frame.type === 'FILE_OFFER') {
      if (this.transfers.has(id)) return;
      if (this.transfers.size >= 2) { this.raw(endpoint, id, 'FILE_CANCEL'); return; }
      const transfer: Transfer = { id, endpoint, direction: 'receive', stage: 'WAITING',
        offset: 0, finish: false, touched: performance.now(), controller: new AbortController() };
      this.transfers.set(id, transfer);
      try {
        const metadata = await this.dependencies.get(id, transfer.controller.signal);
        if (!this.live(transfer)) return;
        if (metadata.id !== id || metadata.state !== 'AVAILABLE'
          || metadata.conversationId !== endpoint.link().conversationId
          || metadata.ownerId !== endpoint.link().remoteAccountId) throw new Error('INVALID_FILE_OFFER');
        transfer.metadata = metadata; transfer.stage = 'OFFERED'; this.state(transfer);
      } catch { this.cancel(id); }
      return;
    }
    const transfer = this.transfers.get(id);
    if (!transfer || transfer.endpoint !== endpoint || !this.live(transfer)) return;
    transfer.touched = performance.now();
    if (frame.type === 'FILE_CANCEL') { this.finish(transfer, 'CANCELLED'); return; }
    if (frame.type === 'FILE_ACCEPT' && transfer.direction === 'send' && transfer.stage === 'WAITING') {
      transfer.stage = 'TRANSFERRING'; this.state(transfer);
      void this.pump(transfer).catch(() => this.cancel(id));
    } else if (frame.type === 'FILE_FINISH' && transfer.direction === 'receive' && transfer.stage === 'TRANSFERRING') {
      if (frame.sha256 !== transfer.metadata?.sha256 || frame.sizeBytes !== transfer.metadata?.sizeBytes) throw new Error('INVALID_FILE_FINISH');
      transfer.finish = true;
      await this.verify(transfer);
    } else if (frame.type === 'FILE_COMPLETE' && transfer.direction === 'send' && transfer.finish) {
      if (frame.sha256 !== transfer.metadata?.sha256 || frame.sizeBytes !== transfer.metadata?.sizeBytes) throw new Error('INVALID_FILE_COMPLETE');
      this.finish(transfer, 'COMPLETE');
    } else throw new Error('INVALID_FILE_STATE');
  }

  accept(id: string): void {
    const transfer = this.transfers.get(id);
    if (!transfer || transfer.direction !== 'receive' || transfer.stage !== 'OFFERED'
      || !transfer.metadata || !this.live(transfer)) return;
    transfer.buffer = new Uint8Array(transfer.metadata.sizeBytes);
    transfer.stage = 'TRANSFERRING'; transfer.touched = performance.now();
    this.send(transfer, 'FILE_ACCEPT'); this.state(transfer);
  }

  async binary(endpoint: FileEndpoint, raw: unknown): Promise<void> {
    const frame = decodeFileChunk(raw);
    const transfer = this.transfers.get(frame.id);
    if (!transfer || transfer.endpoint !== endpoint || !this.live(transfer)
      || transfer.direction !== 'receive' || transfer.stage !== 'TRANSFERRING' || !transfer.buffer
      || frame.offset !== transfer.offset || frame.payload.length > transfer.buffer.length - transfer.offset) {
      throw new Error('UNEXPECTED_FILE_CHUNK');
    }
    transfer.buffer.set(frame.payload, transfer.offset); transfer.offset += frame.payload.length;
    transfer.touched = performance.now(); this.state(transfer);
    await this.verify(transfer);
  }

  cancel(id: string): void {
    const transfer = this.transfers.get(id);
    if (!transfer) return;
    try { if (transfer.endpoint.live()) this.send(transfer, 'FILE_CANCEL'); } catch { /* Server copy remains available. */ }
    this.finish(transfer, 'CANCELLED');
  }
  detach(endpoint: FileEndpoint): void {
    for (const transfer of this.transfers.values()) if (transfer.endpoint === endpoint) this.finish(transfer, 'CANCELLED');
  }
  close(): void {
    this.closed = true; clearInterval(this.timer);
    for (const transfer of this.transfers.values()) this.finish(transfer, 'CANCELLED');
  }

  private async pump(transfer: Transfer): Promise<void> {
    const file = transfer.file!;
    const maximum = transfer.endpoint.maximum();
    const chunkSize = Math.min(FILE_CHUNK_BYTES, maximum > 0 ? maximum - 32 : FILE_CHUNK_BYTES);
    if (chunkSize < 1) throw new Error('FILE_CHANNEL_TOO_SMALL');
    while (transfer.offset < file.size) {
      if (!this.live(transfer)) return;
      while (transfer.endpoint.buffered() > 131072) {
        if (!this.live(transfer)) return;
        await this.pause(25, transfer.controller.signal);
      }
      const offset = transfer.offset;
      const chunk = await file.slice(offset, offset + chunkSize).arrayBuffer();
      if (!this.live(transfer)) return;
      transfer.endpoint.binary(encodeFileChunk(transfer.id, offset, chunk));
      transfer.offset += chunk.byteLength; transfer.touched = performance.now(); this.state(transfer);
      // Pace below the Mini TURN per-allocation byte budget; bufferedAmount still governs backpressure.
      await this.pause(25, transfer.controller.signal);
    }
    if (!this.live(transfer)) return;
    transfer.finish = true;
    this.send(transfer, 'FILE_FINISH', { sha256: transfer.metadata!.sha256, sizeBytes: transfer.metadata!.sizeBytes });
  }
  private async verify(transfer: Transfer): Promise<void> {
    if (!transfer.finish || transfer.stage !== 'TRANSFERRING' || !transfer.buffer
      || transfer.offset !== transfer.metadata?.sizeBytes || !this.live(transfer)) return;
    transfer.stage = 'HASHING'; this.state(transfer);
    const digest = await this.dependencies.hash(transfer.buffer.buffer);
    if (!this.live(transfer)) return;
    if (digest !== transfer.metadata.sha256) { this.cancel(transfer.id); return; }
    this.dependencies.cache.put(transfer.metadata, transfer.buffer.buffer);
    this.send(transfer, 'FILE_COMPLETE', { sha256: digest, sizeBytes: transfer.offset });
    this.finish(transfer, 'COMPLETE');
  }
  private send(transfer: Transfer, type: string, extra: object = {}): void {
    this.raw(transfer.endpoint, transfer.id, type, extra);
  }
  private raw(endpoint: FileEndpoint, id: string, type: string, extra: object = {}): void {
    if (!endpoint.live()) throw new Error('FILE_LINK_CLOSED');
    const link = endpoint.link();
    endpoint.control({ version: 1, type, linkId: link.id, generation: link.generation,
      policyVersion: link.policyVersion, conversationId: link.conversationId, transferId: id, ...extra });
  }
  private live(transfer: Transfer): boolean {
    return !this.closed && !transfer.controller.signal.aborted && transfer.endpoint.live()
      && this.transfers.get(transfer.id) === transfer;
  }
  private finish(transfer: Transfer, stage: FileStage): void {
    transfer.stage = stage; this.state(transfer);
    transfer.controller.abort(); transfer.buffer = undefined; transfer.file = undefined;
    this.transfers.delete(transfer.id);
  }
  private state(transfer: Transfer): void {
    if (!transfer.metadata) return;
    this.dependencies.update({ id: transfer.id, conversationId: transfer.metadata.conversationId,
      filename: transfer.metadata.filename, sizeBytes: transfer.metadata.sizeBytes, direction: transfer.direction,
      stage: transfer.stage, attachment: transfer.metadata,
      progress: transfer.metadata.sizeBytes ? transfer.offset / transfer.metadata.sizeBytes : transfer.stage === 'COMPLETE' ? 1 : 0 });
  }
  private pause(milliseconds: number, signal: AbortSignal): Promise<void> {
    if (this.dependencies.pause) return this.dependencies.pause(milliseconds, signal);
    return new Promise((resolve, reject) => {
      if (signal.aborted) { reject(new Error('ABORTED')); return; }
      const abort = () => { clearTimeout(timer); reject(new Error('ABORTED')); };
      const timer = setTimeout(() => { signal.removeEventListener('abort', abort); resolve(); }, milliseconds);
      signal.addEventListener('abort', abort, { once: true });
    });
  }
}
