/**
 * Tin canonical có protocolVersion=1 và persistence=persisted để xác nhận bản lưu server.
 * Echo/lịch sử của cơ chế cũ không có persistence nên không được tự coi là đã giao nhận.
 */
export interface ChatMessage {
  id: string;
  conversationId: string;
  senderId: string;
  senderName?: string;
  content: string;
  sequenceNumber: number;
  createdAt: string;
  clientMessageId?: string;
  receiptStatus?: 'DELIVERED' | 'READ';
  protocolVersion?: number;
  persistence?: 'persisted';
  kind?: string;
  attachmentId?: string | null;
  receivedAt?: string | null;
  readAt?: string | null;
}

export interface Conversation {
  id: string;
  partnerId: string;
  partnerName: string;
  lastMessage?: string;
  lastMessageAt?: string;
  updatedAt?: string;
  unreadCount?: number;
}

export interface CreateConversationRequest {
  partnerId: string;
}

export interface ChatMessageSendPayload {
  conversationId: string;
  content: string;
  clientMessageId: string;
  attachmentId?: string;
}

export interface MarkReadPayload {
  messageId: string;
}

/**
 * QUEUED/PERSISTED/FAILED dùng cho đường lưu bền vững. Đường publish cũ có thể ở UNKNOWN
 * nếu timeout; UNKNOWN không chứng minh gửi thất bại và không được tự động gửi lại bằng ID mới.
 */
export type LocalSendState =
    | 'PEER_PENDING'
    | 'QUEUED'
    | 'PERSISTED'
    | 'FAILED'
    | 'SENDING'
    | 'SERVER_ACCEPTED'
    | 'UNKNOWN';

export interface ChatViewMessage {
  id: string;
  conversationId: string;
  senderId: string;
  senderName?: string;
  content: string;
  kind?: string;
  attachmentId?: string | null;
  sequenceNumber: number | null;
  createdAt: string;
  clientMessageId?: string;
  sendState?: LocalSendState;
  errorCode?: string;
  persistence?: 'persisted';
  receivedAt?: string | null;
  readAt?: string | null;
}

export type ChatConnectionStatus =
    | 'IDLE'
    | 'CONNECTING'
    | 'CONNECTED'
    | 'RECONNECTING'
    | 'ERROR';

export type SendTextResult =
    | { ok: true; clientMessageId: string }
    | {
  ok: false;
  code:
      | 'NOT_CONNECTED'
      | 'INVALID_CONTENT'
      | 'TOO_MANY_PENDING'
      | 'PUBLISH_FAILED'
      | 'LOCAL_STORAGE_FAILED';
};

/**
 * Bộ trạng thái dự kiến dùng khi bổ sung transport P2P; các trường đang dùng cho UI
 * hiện nằm trực tiếp trong ChatMessage/ChatViewMessage.
 */
export interface MessageLifecycle {
  delivery: 'pending' | 'received' | 'failed';
  persistence: 'pending' | 'persisted' | 'failed';
  readAt: string | null;
  transport: 'server' | 'relay' | 'direct';
}
export interface SyncPage { messages: ChatMessage[]; nextSequence: number; hasMore: boolean }
export interface InboxState { conversationId: string; unreadCount: number; readSequence: number }
export interface ReceiptEvent {
  messageId: string; conversationId: string; recipientId: string;
  receivedAt: string; readAt: string | null; readSequence: number;
}
