import type {
    ChatMessage,
    ChatViewMessage,
} from '../../types/chat.types';
import { isUuid } from './chatValidation';

export const MAX_TEXT_BYTES = 8 * 1024;
export const MAX_MESSAGE_FRAME_BYTES = 64 * 1024;

const encoder = new TextEncoder();

export function utf8Size(value: string): number {
    return encoder.encode(value).byteLength;
}

function isRecord(value: unknown): value is Record<string, unknown> {
    return (
        typeof value === 'object' &&
        value !== null &&
        !Array.isArray(value)
    );
}

/**
 * Kiểm tra dữ liệu nhận từ REST/STOMP trước khi đưa vào store: kích thước frame,
 * kiểu các trường, sequence nguyên an toàn và timestamp hợp lệ.
 * Chỉ giữ persistence=persisted khi protocolVersion khớp; echo cũ không được tự nâng trạng thái.
 */
export function parseChatMessage(body: string): ChatMessage | null {
    if (utf8Size(body) > MAX_MESSAGE_FRAME_BYTES) return null;

    let value: unknown;

    try {
        value = JSON.parse(body);
    } catch {
        return null;
    }

    if (!isRecord(value)) return null;

    if (
        typeof value.id !== 'string' ||
        typeof value.conversationId !== 'string' ||
        typeof value.senderId !== 'string' ||
        typeof value.content !== 'string' ||
        typeof value.createdAt !== 'string' ||
        typeof value.sequenceNumber !== 'number' ||
        !Number.isSafeInteger(value.sequenceNumber) ||
        value.sequenceNumber < 1 ||
        !Number.isFinite(Date.parse(value.createdAt))
    ) {
        return null;
    }

    if (
        value.clientMessageId !== undefined &&
        value.clientMessageId !== null &&
        typeof value.clientMessageId !== 'string'
    ) {
        return null;
    }

    const validTimestamp = (input: unknown) => input == null ||
        (typeof input === 'string' && Number.isFinite(Date.parse(input)));
    if (!validTimestamp(value.receivedAt) || !validTimestamp(value.readAt)) return null;
    if (value.persistence != null && (value.persistence !== 'persisted' || value.protocolVersion !== 1)) return null;
    if (value.kind === 'FILE' && !isUuid(value.attachmentId)) return null;
    if (value.attachmentId != null && (value.kind !== 'FILE' || !isUuid(value.attachmentId))) return null;
    return {
        persistence: value.persistence === 'persisted' ? 'persisted' : undefined,
        protocolVersion: value.protocolVersion === 1 ? 1 : undefined,
        kind: typeof value.kind === 'string' ? value.kind : undefined,
        attachmentId: typeof value.attachmentId === 'string' ? value.attachmentId : undefined,
        receivedAt: value.persistence === 'persisted' ? value.receivedAt as string | null : undefined,
        readAt: value.persistence === 'persisted' ? value.readAt as string | null : undefined,
        id: value.id,
        conversationId: value.conversationId,
        senderId: value.senderId,
        content: value.content,
        sequenceNumber: value.sequenceNumber,
        createdAt: value.createdAt,
        senderName:
            typeof value.senderName === 'string'
                ? value.senderName
                : undefined,
        clientMessageId:
            typeof value.clientMessageId === 'string'
                ? value.clientMessageId
                : undefined,
    };
}

// Identity phía client phải gồm cả hội thoại và người gửi. Cùng một UUID từ người khác
// không được dùng để xóa/thay tin optimistic của account hiện tại.
function correlationKey(message: ChatViewMessage): string | null {
    if (!message.clientMessageId) return null;

    return [
        message.conversationId,
        message.senderId,
        message.clientMessageId,
    ].join(':');
}

/**
 * Hợp nhất lịch sử REST với lớp realtime mà không tạo hai bong bóng cho cùng một tin.
 * Tin canonical đã có sequence ưu tiên hơn bản optimistic; receipt đã biết không bị
 * snapshot cũ ghi lùi. Tin đang chờ có sequence=null được hiển thị sau các tin đã lưu.
 */
export function mergeChatMessages(
    history: ChatMessage[],
    realtime: ChatViewMessage[]
): ChatViewMessage[] {
    const byId = new Map<string, ChatViewMessage>();
    const canonicalByClientId = new Map<string, string>();

    for (const message of history) {
        const view: ChatViewMessage = {
            persistence: message.persistence,
            receivedAt: message.receivedAt,
            readAt: message.readAt,
            sendState: message.persistence === 'persisted' ? 'PERSISTED' : undefined,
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
        };

        byId.set(view.id, view);

        const key = correlationKey(view);
        if (key) canonicalByClientId.set(key, view.id);
    }

    for (const message of realtime) {
        const key = correlationKey(message);
        const canonicalId = key
            ? canonicalByClientId.get(key)
            : undefined;

        // Lịch sử canonical luôn thắng optimistic còn sót.
        if (canonicalId && message.sequenceNumber === null) {
            continue;
        }

        if (canonicalId && canonicalId !== message.id) {
            byId.delete(canonicalId);
        }

        const previous = byId.get(message.id);
        byId.set(message.id, { ...message,
            persistence: previous?.persistence ?? message.persistence,
            readAt: previous?.readAt ?? message.readAt,
            receivedAt: previous?.receivedAt ?? message.receivedAt,
        });

        if (key && message.sequenceNumber !== null) {
            canonicalByClientId.set(key, message.id);
        }
    }

    return [...byId.values()].sort((left, right) => {
        if (
            left.sequenceNumber !== null &&
            right.sequenceNumber !== null
        ) {
            return left.sequenceNumber - right.sequenceNumber;
        }

        if (left.sequenceNumber !== null) return -1;
        if (right.sequenceNumber !== null) return 1;

        return (
            Date.parse(left.createdAt) - Date.parse(right.createdAt) ||
            left.id.localeCompare(right.id)
        );
    });
}
