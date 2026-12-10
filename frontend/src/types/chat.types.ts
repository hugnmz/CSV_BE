export interface ChatMessage {
  id: string;
  conversationId: string;
  senderId: string;
  senderName?: string;
  content: string;
  sequenceNumber: number;
  createdAt: string;
  clientMessageId?: string;
  protocolVersion?: number;
  persistence?: 'persisted' | 'local';
  kind?: string;
  metadata?: string;
  attachmentId?: string | null;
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

export interface ChatIngestResponse {
  acceptedClientMessageIds: string[];
  status: 'SENT';
  acceptedAt: string;
}

export interface ChatCapabilities {
  protocolVersion: number;
  durable: boolean;
  peer?: boolean;
  attachments?: boolean;
  call?: boolean;
}

export type LocalSendState =
  | 'QUEUED'
  | 'SENDING'
  | 'SENT'
  | 'PERSISTED'
  | 'PEER_RECEIVED'
  | 'FAILED';

export interface ChatViewMessage {
  id: string;
  conversationId: string;
  senderId: string;
  senderName?: string;
  content: string;
  kind?: string;
  metadata?: string;
  attachmentId?: string | null;
  sequenceNumber: number | null;
  createdAt: string;
  clientMessageId?: string;
  sendState?: LocalSendState;
  errorCode?: string;
  persistence?: 'persisted' | 'local';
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

export interface SyncPage {
  messages: ChatMessage[];
  nextSequence: number;
  hasMore: boolean;
}

export interface InboxState {
  conversationId: string;
  unreadCount: number;
  readSequence: number;
}
