import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type {
  ChatCapabilities,
  ChatIngestResponse,
  ChatMessage,
  ChatMessageSendPayload,
  InboxState,
  SyncPage,
} from '../types/chat.types';
import { parseChatMessage } from '../service/chat/chatProtocol';

function dataOf<T>(response: ApiResponse<T>): T {
  if (!response.success || response.data == null) throw new Error('INVALID_CHAT_RESPONSE');
  return response.data;
}

function canonical(value: unknown): ChatMessage {
  const message = parseChatMessage(JSON.stringify(value));
  if (!message || message.persistence !== 'persisted') throw new Error('INVALID_CANONICAL_MESSAGE');
  return message;
}

export const chatSyncApi = {
  async capabilities(signal: AbortSignal): Promise<ChatCapabilities> {
    return dataOf(
      (await api.get<ApiResponse<ChatCapabilities>>('/chat/capabilities', { signal, timeout: 10_000 })).data
    );
  },

  async sendBatch(messages: ChatMessageSendPayload[], signal: AbortSignal): Promise<ChatIngestResponse> {
    const result = dataOf(
      (
        await api.post<ApiResponse<ChatIngestResponse>>(
          '/chat/messages/batch',
          { messages },
          { signal, timeout: 15_000 }
        )
      ).data
    );
    if (!Array.isArray(result.acceptedClientMessageIds) || result.status !== 'SENT') {
      throw new Error('INVALID_INGEST_RESPONSE');
    }
    return result;
  },

  async sync(conversation: string, afterSequence: number, signal: AbortSignal): Promise<SyncPage> {
    const page = dataOf(
      (
        await api.get<ApiResponse<SyncPage>>(`/chat/conversations/${conversation}/sync`, {
          signal,
          timeout: 15_000,
          params: { afterSequence },
        })
      ).data
    );
    if (
      !Array.isArray(page.messages) ||
      page.messages.length > 100 ||
      !Number.isSafeInteger(page.nextSequence) ||
      page.nextSequence < afterSequence ||
      typeof page.hasMore !== 'boolean'
    ) {
      throw new Error('INVALID_SYNC_PAGE');
    }
    const messages = page.messages.map(canonical);
    let cursor = afterSequence;
    for (const message of messages) {
      if (message.conversationId !== conversation || message.sequenceNumber <= cursor) {
        throw new Error('INVALID_SYNC_ORDER');
      }
      cursor = message.sequenceNumber;
    }
    if (cursor !== page.nextSequence || (page.hasMore && cursor === afterSequence)) {
      throw new Error('INVALID_SYNC_CURSOR');
    }
    return { ...page, messages };
  },

  async inbox(signal: AbortSignal): Promise<InboxState[]> {
    return dataOf((await api.get<ApiResponse<InboxState[]>>('/chat/inbox', { signal, timeout: 15_000 })).data);
  },
};
