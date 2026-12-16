import { create } from 'zustand';
import { useChatStore } from './chatStore';
import type { ChatConnectionStatus, ChatMessage, ChatViewMessage } from '../types/chat.types';

const MAX_RECENT_MESSAGES = 500;

interface ChatRuntimeState {
  accountId: string | null;
  connection: ChatConnectionStatus;
  error: string | null;
  localError: string | null;
  durable: boolean;
  attachments: boolean;
  unread: Record<string, number>;
  messages: ChatViewMessage[];
  setAttachments: (enabled: boolean) => void;
  setDurable: (enabled: boolean) => void;
  setLocalError: (error: string | null) => void;
  setUnread: (unread: Record<string, number>) => void;
  incrementUnread: (conversationId: string) => void;
  clearConversationUnread: (conversationId: string) => void;
  removePending: (id: string) => void;
  upsertPending: (message: ChatViewMessage) => void;
  markSending: (clientMessageId: string) => void;
  receive: (message: ChatMessage) => void;
  reset: (accountId: string | null) => void;
  setConnection: (connection: ChatConnectionStatus, error?: string | null) => void;
}

function sameMessage(left: ChatViewMessage, right: ChatViewMessage): boolean {
  if (left.id === right.id) return true;
  return Boolean(
    left.clientMessageId &&
      right.clientMessageId &&
      left.clientMessageId === right.clientMessageId &&
      left.senderId === right.senderId &&
      left.conversationId === right.conversationId
  );
}

function compact(messages: ChatViewMessage[]): ChatViewMessage[] {
  const unresolved = messages.filter(
    message =>
      message.sendState === 'QUEUED' ||
      message.sendState === 'FAILED' ||
      message.sendState === 'SENDING'
  );
  const resolved = messages
    .filter(
      message =>
        message.sendState !== 'QUEUED' &&
        message.sendState !== 'FAILED' &&
        message.sendState !== 'SENDING'
    )
    .slice(-MAX_RECENT_MESSAGES);
  return [...resolved, ...unresolved];
}

// thực hiện gửi ngay khi người dùng send với status QUEUEd
export const useChatRuntimeStore = create<ChatRuntimeState>(set => ({
  accountId: null,
  connection: 'IDLE',
  error: null,
  localError: null,
  durable: true,
  attachments: false,
  unread: {},
  messages: [],
  setDurable: durable => set({ durable }),
  setAttachments: attachments => set({ attachments }),
  setLocalError: localError => set({ localError }),
  setUnread: unread => set({ unread }),
  incrementUnread: conversationId =>
    set(state => {
      const next = {
        ...state.unread,
        [conversationId]: (state.unread[conversationId] ?? 0) + 1,
      };
      const total = Object.values(next).reduce((sum, count) => sum + count, 0);
      useChatStore.setState({ unreadCount: total });
      return { unread: next };
    }),
  clearConversationUnread: conversationId =>
    set(state => {
      if (!state.unread[conversationId]) return state;
      const next = { ...state.unread };
      delete next[conversationId];
      const total = Object.values(next).reduce((sum, count) => sum + count, 0);
      useChatStore.setState({ unreadCount: total });
      return { unread: next };
    }),
  removePending: id =>
    set(state => ({
      messages: state.messages.filter(
        message => message.clientMessageId !== id || (message.sequenceNumber !== null && message.sequenceNumber > 0)
      ),
    })),
  upsertPending: message =>
    set(state => {
      if (
        state.messages.some(
          item => sameMessage(item, message) && (item.persistence === 'persisted' || item.sendState === 'SENT')
        )
      ) {
        return state;
      }
      return {
        messages: compact([...state.messages.filter(item => !sameMessage(item, message)), message]),
      };
    }),
  markSending: clientMessageId =>
    set(state => ({
      messages: state.messages.map(message =>
        message.clientMessageId === clientMessageId && message.sendState === 'QUEUED'
          ? { ...message, sendState: 'SENDING' }
          : message
      ),
    })),
  reset: accountId =>
    set({
      accountId,
      connection: 'IDLE',
      error: null,
      messages: [],
      localError: null,
      durable: Boolean(accountId),
      attachments: false,
      unread: {},
    }),
  setConnection: (connection, error = null) => set({ connection, error }),
  receive: message =>
    set(state => {
      const previous = state.messages.find(item => sameMessage(item, message as unknown as ChatViewMessage));
      const isPersisted = message.persistence === 'persisted' || previous?.persistence === 'persisted';
      const sequenceNumber =
        isPersisted && message.sequenceNumber > 0
          ? message.sequenceNumber
          : previous?.sequenceNumber && previous.sequenceNumber > 0
            ? previous.sequenceNumber
            : null;

      const incoming: ChatViewMessage = {
        persistence: isPersisted ? 'persisted' : message.persistence ?? previous?.persistence,
        id: isPersisted && message.persistence === 'persisted' ? message.id : previous?.id ?? message.id,
        conversationId: message.conversationId,
        senderId: message.senderId,
        senderName: message.senderName ?? previous?.senderName,
        content: message.content,
        kind: message.kind ?? previous?.kind,
        metadata: message.metadata ?? previous?.metadata,
        attachmentId: message.attachmentId ?? previous?.attachmentId,
        sequenceNumber,
        createdAt: message.createdAt,
        clientMessageId: message.clientMessageId ?? previous?.clientMessageId,
        sendState: isPersisted
          ? 'PERSISTED'
          : message.senderId === state.accountId
            ? 'SENT'
            : 'PEER_RECEIVED',
      };

      const others = state.messages.filter(item => !sameMessage(item, incoming));
      return {
        messages: compact([...others, incoming]),
      };
    }),
}));
