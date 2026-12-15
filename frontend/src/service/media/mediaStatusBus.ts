import type { Client, StompSubscription } from '@stomp/stompjs';
import type { UploadStatus } from '../../types/media.types';

export interface MediaStatusEvent {
  uploadId: string;
  status: UploadStatus;
  mediaAssetId: string | null;
  chatAttachmentId: string | null;
  errorCode: string | null;
}

type Listener = (event: MediaStatusEvent) => void;

/**
 * Bus lắng nghe STOMP /user/queue/media-status cho trạng thái xử lý video (READY/REJECTED/FAILED),
 * triển khai SignalingAttachment để gắn trực tiếp vào RealtimeSession hiện có.
 */
class MediaStatusBus {
  private client: Client | null = null;
  private subscription: StompSubscription | null = null;
  private readonly listeners = new Map<string, Set<Listener>>();

  attach(client: Client): void {
    this.detach();
    this.client = client;
    this.subscription = client.subscribe('/user/queue/media-status', (frame) => {
      try {
        const event = JSON.parse(frame.body) as MediaStatusEvent;
        if (!event?.uploadId) return;
        const set = this.listeners.get(event.uploadId);
        if (!set) return;
        for (const listener of Array.from(set)) {
          listener(event);
        }
      } catch {
        // Bỏ qua payload lỗi định dạng
      }
    });
  }

  detach(expected?: Client): void {
    if (expected && this.client !== expected) return;
    try {
      this.subscription?.unsubscribe();
    } catch {
      // ignore
    }
    this.subscription = null;
    this.client = null;
  }

  subscribe(uploadId: string, listener: Listener): () => void {
    let set = this.listeners.get(uploadId);
    if (!set) {
      set = new Set();
      this.listeners.set(uploadId, set);
    }
    set.add(listener);
    return () => {
      const current = this.listeners.get(uploadId);
      if (!current) return;
      current.delete(listener);
      if (current.size === 0) {
        this.listeners.delete(uploadId);
      }
    };
  }
}

export const mediaStatusBus = new MediaStatusBus();
