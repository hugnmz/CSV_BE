import type { ChatAttachment } from '../../api/chatAttachmentApi';

/** Volatile, bounded verified bytes only. Authorization is rechecked before every download. */
export class ChatFileCache {
  private readonly files = new Map<string, { bytes: ArrayBuffer; hash: string | null; expires: number }>();
  put(attachment: ChatAttachment, bytes: ArrayBuffer): void {
    if (attachment.state !== 'AVAILABLE' || bytes.byteLength !== attachment.sizeBytes) return;
    this.files.delete(attachment.id);
    while (this.files.size >= 2) this.files.delete(this.files.keys().next().value!);
    this.files.set(attachment.id, { bytes, hash: attachment.sha256, expires: performance.now() + 600000 });
  }
  get(attachment: ChatAttachment): ArrayBuffer | undefined {
    const cached = this.files.get(attachment.id);
    if (!cached || cached.expires < performance.now() || attachment.state !== 'AVAILABLE' || cached.hash !== attachment.sha256) {
      this.files.delete(attachment.id); return;
    }
    return cached.bytes;
  }
  clear(): void { this.files.clear(); }
}
export const chatFileCache = new ChatFileCache();
