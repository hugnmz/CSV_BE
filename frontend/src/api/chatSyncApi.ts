import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type { ChatMessage, ChatMessageSendPayload, SyncPage, InboxState } from '../types/chat.types';
import { parseChatMessage } from '../service/chat/chatProtocol';

// Mọi REST API của project trả ApiResponse. Chỉ đưa data hợp lệ cho service;
// không để service/UI phải tự bóc envelope hoặc vô tình coi response lỗi là canonical.
function dataOf<T>(response: ApiResponse<T>): T {
  if (!response.success || response.data == null) throw new Error('INVALID_CHAT_RESPONSE');
  return response.data;
}

// Canonical phải qua cùng bộ kiểm tra định dạng với message STOMP và có persistence rõ ràng.
// HTTP 200 đơn thuần không đủ để xóa một tin đang nằm trong outbox local.
function canonical(value: unknown): ChatMessage {
  const message = parseChatMessage(JSON.stringify(value));
  if (!message || message.persistence !== 'persisted') throw new Error('INVALID_CANONICAL_MESSAGE');
  return message;
}
export const chatSyncApi = {
  async capabilities(signal: AbortSignal) {
    return dataOf((await api.get<ApiResponse<{ protocolVersion: number; durable: boolean; peer?: boolean; attachments?: boolean }>>('/chat/capabilities', { signal, timeout: 10_000 })).data);
  },
  async send(payload: ChatMessageSendPayload, signal: AbortSignal) {
    return canonical(dataOf((await api.post<ApiResponse<unknown>>('/chat/messages', payload, { signal, timeout: 15_000 })).data));
  },
  async sync(conversation: string, afterSequence: number, signal: AbortSignal): Promise<SyncPage> {
    const page = dataOf((await api.get<ApiResponse<SyncPage>>(`/chat/conversations/${conversation}/sync`,
      { signal, timeout: 15_000, params: { afterSequence } })).data);
    if (!Array.isArray(page.messages) || page.messages.length > 100 || !Number.isSafeInteger(page.nextSequence)
        || page.nextSequence < afterSequence || typeof page.hasMore !== 'boolean') throw new Error('INVALID_SYNC_PAGE');
    const messages = page.messages.map(canonical);
    let cursor = afterSequence;
    for (const message of messages) {
      if (message.conversationId !== conversation || message.sequenceNumber <= cursor) throw new Error('INVALID_SYNC_ORDER');
      cursor = message.sequenceNumber;
    }
    if (cursor !== page.nextSequence || (page.hasMore && cursor === afterSequence)) throw new Error('INVALID_SYNC_CURSOR');
    return { ...page, messages };
  },
  async inbox(signal: AbortSignal) {
    return dataOf((await api.get<ApiResponse<InboxState[]>>('/chat/inbox', { signal, timeout: 15_000 })).data);
  },
  async snapshots(ids: string[], signal: AbortSignal) {
    const rows = dataOf((await api.post<ApiResponse<unknown[]>>('/chat/snapshots', ids, { signal, timeout: 15_000 })).data);
    return rows.map(canonical);
  },
  async receipt(messageId: string, type: 'RECEIVED' | 'READ', signal: AbortSignal): Promise<ChatMessage> {
    await api.post('/chat/receipts', { messageId, type }, { signal, timeout: 15_000 });
    // Sau ACK, lấy canonical snapshot để gồm cả READ được suy ra từ watermark account.
    // Service dùng snapshot này cập nhật local và chỉ xóa đúng receipt đã gửi thành công.
    return (await this.snapshots([messageId], signal))[0];
  },
};
