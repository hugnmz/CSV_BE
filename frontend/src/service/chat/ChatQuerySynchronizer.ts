import type { QueryClient } from '@tanstack/react-query';
import { useAuthStore } from '../../stores/authStore';
import type { ChatMessage, Conversation } from '../../types/chat.types';
import { chatKeys } from './chatKeys';

/**
 * Cập nhật React Query theo phạm vi account, tách khỏi lifecycle của cửa sổ chat.
 * Không ghi đè preview bằng event cũ và gom invalidation để giảm số lần gọi REST liên tiếp.
 */
export class ChatQuerySynchronizer {
  private timer?: ReturnType<typeof setTimeout>;
  private disposed = false;
  private readonly accountId: string;
  private readonly sessionVersion: number;
  private readonly queryClient: QueryClient;

  constructor(queryClient: QueryClient, accountId: string, sessionVersion: number) {
    this.queryClient = queryClient;
    this.accountId = accountId;
    this.sessionVersion = sessionVersion;
  }

  private isCurrent(): boolean {
    const auth = useAuthStore.getState();
    return !this.disposed && auth.user?.id === this.accountId && auth.sessionVersion === this.sessionVersion;
  }

  /**
   * Cập nhật preview/thứ tự hội thoại nếu event còn thuộc phiên hiện tại. Tin có
   * createdAt cũ hơn preview đang có không được kéo danh sách về trạng thái cũ.
   */
  receive(message: ChatMessage): void {
    if (!this.isCurrent()) return;
    this.queryClient.setQueryData<Conversation[]>(chatKeys.conversations(this.accountId), existing => {
      if (!existing) return existing;
      return existing.map(conversation => {
        if (conversation.id !== message.conversationId
            || Date.parse(conversation.lastMessageAt ?? '1970-01-01') > Date.parse(message.createdAt)) {
          return conversation;
        }
        return { ...conversation, lastMessage: message.content,
          lastMessageAt: message.createdAt, updatedAt: message.createdAt };
      }).sort((left, right) => Date.parse(right.lastMessageAt ?? '1970-01-01')
        - Date.parse(left.lastMessageAt ?? '1970-01-01'));
    });
    this.refreshConversations();
  }

  /**
   * Gom các yêu cầu làm mới trong một cửa sổ 1 giây; REST sẽ lấy lại danh sách
   * chính thức, kể cả hội thoại chưa có sẵn trong cache.
   */
  refreshConversations(): void {
    if (!this.isCurrent() || this.timer !== undefined) return;
    this.timer = setTimeout(() => {
      this.timer = undefined;
      if (this.isCurrent()) void this.queryClient.invalidateQueries({ queryKey: chatKeys.conversations(this.accountId) });
    }, 1000);
  }

  reconnect(): void {
    if (this.isCurrent()) void this.queryClient.invalidateQueries({ queryKey: chatKeys.account(this.accountId) });
  }

  /**
   * Vô hiệu callback và hủy timer khi đổi account/unmount để cache phiên mới
   * không bị một tác vụ của phiên trước cập nhật muộn.
   */
  dispose(): void {
    this.disposed = true;
    if (this.timer !== undefined) clearTimeout(this.timer);
  }
}
