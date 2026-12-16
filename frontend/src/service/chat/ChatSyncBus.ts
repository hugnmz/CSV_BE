import type { Client, StompSubscription } from '@stomp/stompjs';

export interface ChatSyncNudgeEvent {
  conversationId: string;
  latestSequence: number;
}

type Listener = (event: ChatSyncNudgeEvent) => void;

/**
 * Bus lắng nghe STOMP /user/queue/chat-sync báo có tin nhắn mới đã commit DB,
 * dùng làm fallback đồng bộ ngay lập tức khi WebRTC P2P không khả dụng.
 */
class ChatSyncBus {
  private client: Client | null = null;
  private subscription: StompSubscription | null = null;
  private readonly listeners = new Set<Listener>();

  attach(client: Client): void {
    this.detach();
    this.client = client;
    this.subscription = client.subscribe('/user/queue/chat-sync', frame => {
      try {
        const parsed = JSON.parse(frame.body) as Partial<ChatSyncNudgeEvent>;
        if (typeof parsed?.conversationId !== 'string' || !parsed.conversationId) return;
        const latestSequence = typeof parsed.latestSequence === 'number' ? parsed.latestSequence : 0;
        const event: ChatSyncNudgeEvent = {
          conversationId: parsed.conversationId,
          latestSequence,
        };
        for (const listener of Array.from(this.listeners)) {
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

  onNudge(listener: Listener): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }
}

export const chatSyncBus = new ChatSyncBus();
