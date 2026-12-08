import api from './axiosInstance';
import type { ApiResponse } from '../types/api.types';
import type { Conversation, ChatMessage, CreateConversationRequest } from '../types/chat.types';
import type { CursorPageResponse } from '../types/listing.types';

export const chatApi = {
  /**
   * Tạo hoặc lấy hội thoại duy nhất với một người, không phụ thuộc nơi mở chat.
   */
  getOrCreateConversation: async (data: CreateConversationRequest): Promise<Conversation> => {
    const res = await api.post<ApiResponse<Conversation>>('/chat/conversations', data);
    if (!res.data.data) {
      throw new Error(res.data.message || 'Không thể khởi tạo cuộc trò chuyện');
    }
    return res.data.data;
  },

  /**
   * Lấy danh sách các cuộc trò chuyện của người dùng hiện tại
   */
  getUserConversations: async (signal?: AbortSignal): Promise<Conversation[]> => {
    const res = await api.get<ApiResponse<Conversation[]>>('/chat/conversations', { signal });
    return res.data.data ?? [];
  },

  /**
   * Lấy lịch sử tin nhắn của một cuộc trò chuyện dạng Cursor-based
   */
  getConversationMessages: async (
    conversationId: string,
    cursor?: number | null,
    limit = 30,
    signal?: AbortSignal
  ): Promise<CursorPageResponse<ChatMessage>> => {
    const res = await api.get<ApiResponse<CursorPageResponse<ChatMessage>>>(
      `/chat/conversations/${conversationId}/messages`,
      {
        signal,
        params: { cursor: cursor ?? undefined, limit },
      }
    );

    return res.data.data ?? { content: [], nextCursor: null, hasNext: false, pageSize: limit };
  },
};
