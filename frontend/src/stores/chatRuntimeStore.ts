import { create } from 'zustand';
import type { PeerPreview } from '../service/chat/peerProtocol';
import type {
    ChatConnectionStatus,
    ChatMessage,
    ChatViewMessage,
} from '../types/chat.types';

const MAX_RECENT_MESSAGES = 500;
const MAX_PENDING_MESSAGES = 100;
const ECHO_TIMEOUT_MS = 15_000;

interface ChatRuntimeState {
    accountId: string | null;
    connection: ChatConnectionStatus;
    error: string | null;
    localError: string | null;
    durable: boolean;
    attachments: boolean;
    setAttachments: (enabled: boolean) => void;
    unread: Record<string, number>;
    setDurable: (enabled: boolean) => void;
    setLocalError: (error: string | null) => void;
    setUnread: (unread: Record<string, number>) => void;
    removePending: (id: string) => void;
    upsertPending: (message: ChatViewMessage) => void;

    /**
     * Lớp realtime phủ lên lịch sử REST.
     * Không phải bản lưu bền vững.
     */
    messages: ChatViewMessage[];

    reset: (accountId: string | null) => void;
    setConnection: (
        connection: ChatConnectionStatus,
        error?: string | null
    ) => void;

    addPending: (message: ChatViewMessage) => boolean;
    receive: (message: ChatMessage) => void;
    receivePeerPreview: (preview: PeerPreview) => void;
    markUnknown: (clientMessageId: string) => void;
    expirePending: (now: number) => void;
}

// Gộp theo canonical ID hoặc bộ identity đầy đủ; UUID giống nhau từ account/hội thoại
// khác không được coi là cùng một message.
function sameMessage(
    left: ChatViewMessage,
    right: ChatViewMessage
): boolean {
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

    // Không tự loại tin chưa rõ kết quả chỉ để tiết kiệm bộ nhớ.
    const unresolved = messages.filter(
        (message) =>
            message.sendState === 'QUEUED' || message.sendState === 'FAILED' ||
            message.sendState === 'SENDING' ||
            message.sendState === 'UNKNOWN'
    );

    const recent = messages
        .filter(
            (message) =>
                message.sendState !== 'QUEUED' && message.sendState !== 'FAILED' &&
                message.sendState !== 'SENDING' &&
                message.sendState !== 'UNKNOWN'
        )
        .slice(-MAX_RECENT_MESSAGES);

    return [...recent, ...unresolved];

}

export const useChatRuntimeStore = create<ChatRuntimeState>(
    (set, get) => ({
        accountId: null,
        connection: 'IDLE',
        error: null,
        localError: null, durable: false, attachments: false, unread: {},
        messages: [],
        setDurable: (durable) => set({ durable }),
        setAttachments: (attachments) => set({ attachments }),
        setLocalError: (localError) => set({ localError }),
        setUnread: (unread) => set({ unread }),
        removePending: (id) => set(state => ({ messages: state.messages.filter(message => message.clientMessageId !== id || message.sequenceNumber !== null) })),
        // Khôi phục hàng chờ sau reload nhưng không ghi đè một canonical đã được nhận trước đó.
        upsertPending: (message) => set(state => {
            if (state.messages.some(item => sameMessage(item, message) && item.persistence === 'persisted')) return state;
            return { messages: [...state.messages.filter(item => !sameMessage(item, message)), message] };
        }),

        reset: (accountId) =>
            set({
                accountId,
                connection: 'IDLE',
                error: null,
                messages: [], localError: null, durable: false, attachments: false, unread: {},
            }),

        setConnection: (connection, error = null) =>
            set({ connection, error }),

        addPending: (message) => {
            const state = get();

            const unresolvedCount = state.messages.filter(
                (item) =>
                    item.sendState === 'SENDING' ||
                    item.sendState === 'UNKNOWN'
            ).length;

            if (unresolvedCount >= MAX_PENDING_MESSAGES) {
                return false;
            }

            if (state.messages.some((item) => sameMessage(item, message))) {
                return false;
            }

            set({ messages: [...state.messages, message] });
            return true;
        },

        receivePeerPreview: (preview) => set(state => {
            if (!state.accountId || preview.senderId === state.accountId) return state;
            if (state.messages.some(message => message.conversationId === preview.conversationId
                && message.senderId === preview.senderId && message.clientMessageId === preview.clientMessageId)) return state;
            if (state.messages.filter(message => message.sendState === 'PEER_PENDING').length >= 100) return state;
            return { messages: compact([...state.messages, {
                id: `peer:${preview.senderId}:${preview.clientMessageId}`, ...preview,
                sequenceNumber: null, createdAt: new Date().toISOString(), sendState: 'PEER_PENDING',
            }]) };
        }),

        receive: (message) =>
            set((state) => {
                // Nhiều nguồn có thể gửi cùng message: REST, STOMP, catch-up và retry.
                // Giữ receipt đã biết để sự kiện cũ không làm READ trở về chưa đọc.
                const previous = state.messages.find(item => sameMessage(item, message));
                const incoming: ChatViewMessage = {
                    persistence: message.persistence ?? previous?.persistence,
                    receivedAt: previous?.receivedAt ?? message.receivedAt,
                    readAt: previous?.readAt ?? message.readAt,
                    id: message.id,
                    conversationId: message.conversationId,
                    senderId: message.senderId,
                    senderName: message.senderName,
                    content: message.content,
                    kind: message.kind,
                    attachmentId: message.attachmentId,
                    sequenceNumber: message.sequenceNumber,
                    createdAt: message.createdAt,
                    clientMessageId: message.clientMessageId,
                    sendState:
                        message.persistence === 'persisted' ? 'PERSISTED' : message.senderId === state.accountId
                            ? message.persistence === 'persisted' || previous?.persistence === 'persisted' ? 'PERSISTED' : 'SERVER_ACCEPTED'
                            : undefined,
                };

                const others = state.messages.filter(
                    (item) => !sameMessage(item, incoming)
                );

                return {
                    messages: compact([...others, incoming]),
                };
            }),

        markUnknown: (clientMessageId) =>
            set((state) => ({
                messages: state.messages.map((message) =>
                    message.clientMessageId === clientMessageId &&
                    message.sendState === 'SENDING'
                        ? { ...message, sendState: 'UNKNOWN' }
                        : message
                ),
            })),

        // Chỉ timeout tin SENDING của đường legacy. Tin QUEUED trong IndexedDB không tự hết hạn;
        // UNKNOWN không phải thất bại chắc chắn và không được âm thầm xóa.
        expirePending: (now) =>
            set((state) => {
                let changed = false;

                const messages = state.messages.filter(message => {
                    const expired = message.sendState === 'PEER_PENDING' && now - Date.parse(message.createdAt) >= 60_000;
                    if (expired) changed = true;
                    return !expired;
                }).map((message) => {
                    if (
                        message.sendState === 'SENDING' &&
                        now - Date.parse(message.createdAt) >= ECHO_TIMEOUT_MS
                    ) {
                        changed = true;

                        return {
                            ...message,
                            sendState: 'UNKNOWN' as const,
                        };
                    }

                    return message;
                });

                return changed ? { messages } : state;
            }),
    })
);
