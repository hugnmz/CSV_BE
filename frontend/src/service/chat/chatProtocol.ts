import type { ChatMessage, ChatViewMessage } from '../../types/chat.types';
import { isUuid } from './chatValidation';

export const MAX_TEXT_BYTES = 8 * 1024;
export const MAX_MESSAGE_FRAME_BYTES = 64 * 1024;

const encoder = new TextEncoder();

export function utf8Size(value: string): number {
  return encoder.encode(value).byteLength;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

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
    value.sequenceNumber < 0 ||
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

  if (
    value.persistence != null &&
    value.persistence !== 'persisted' &&
    value.persistence !== 'local'
  ) {
    return null;
  }

  if (value.kind === 'FILE' && !isUuid(value.attachmentId)) return null;
  if (value.attachmentId != null && (value.kind !== 'FILE' || !isUuid(value.attachmentId))) return null;

  return {
    persistence:
      value.persistence === 'persisted'
        ? 'persisted'
        : value.persistence === 'local'
          ? 'local'
          : undefined,
    protocolVersion: value.protocolVersion === 1 ? 1 : undefined,
    kind: typeof value.kind === 'string' ? value.kind : undefined,
    metadata: typeof value.metadata === 'string' ? value.metadata : undefined,
    attachmentId: typeof value.attachmentId === 'string' ? value.attachmentId : undefined,
    id: value.id,
    conversationId: value.conversationId,
    senderId: value.senderId,
    content: value.content,
    sequenceNumber: value.sequenceNumber,
    createdAt: value.createdAt,
    senderName: typeof value.senderName === 'string' ? value.senderName : undefined,
    clientMessageId: typeof value.clientMessageId === 'string' ? value.clientMessageId : undefined,
  };
}

function correlationKey(message: ChatViewMessage): string | null {
  if (!message.clientMessageId) return null;
  return [message.conversationId, message.senderId, message.clientMessageId].join(':');
}

export function mergeChatMessages(
  history: ChatMessage[],
  realtime: ChatViewMessage[]
): ChatViewMessage[] {
  const byId = new Map<string, ChatViewMessage>();
  const canonicalByClientId = new Map<string, string>();

  for (const message of history) {
    const view: ChatViewMessage = {
      persistence: message.persistence,
      sendState: message.persistence === 'persisted' ? 'PERSISTED' : 'SENT',
      id: message.id,
      conversationId: message.conversationId,
      senderId: message.senderId,
      senderName: message.senderName,
      content: message.content,
      kind: message.kind,
      metadata: message.metadata,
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
    const canonicalId = key ? canonicalByClientId.get(key) : undefined;

    if (canonicalId && (message.sequenceNumber === null || message.sequenceNumber === 0)) {
      continue;
    }

    if (canonicalId && canonicalId !== message.id) {
      byId.delete(canonicalId);
    }

    const previous = byId.get(message.id);
    byId.set(message.id, {
      ...message,
      persistence: previous?.persistence === 'persisted' ? 'persisted' : message.persistence,
      metadata: message.metadata ?? previous?.metadata,
    });

    if (key && message.sequenceNumber !== null && message.sequenceNumber > 0) {
      canonicalByClientId.set(key, message.id);
    }
  }

  return [...byId.values()].sort((left, right) => {
    const leftHasSeq = left.sequenceNumber !== null && left.sequenceNumber > 0;
    const rightHasSeq = right.sequenceNumber !== null && right.sequenceNumber > 0;

    if (leftHasSeq && rightHasSeq) {
      return (left.sequenceNumber as number) - (right.sequenceNumber as number);
    }

    const timeDiff = Date.parse(left.createdAt) - Date.parse(right.createdAt);
    if (timeDiff !== 0) return timeDiff;

    if (leftHasSeq) return -1;
    if (rightHasSeq) return 1;
    return left.id.localeCompare(right.id);
  });
}
