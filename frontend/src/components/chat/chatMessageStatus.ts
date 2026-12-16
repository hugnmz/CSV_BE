import type { ChatViewMessage } from '../../types/chat.types';

export function chatMessageStatus(message: ChatViewMessage): string {
  if (
    message.persistence === 'persisted' ||
    message.sendState === 'PERSISTED' ||
    message.sendState === 'SENT' ||
    message.sendState === 'PEER_RECEIVED'
  ) {
    return 'Đã gửi';
  }

  switch (message.sendState) {
    case 'QUEUED':
    case 'SENDING':
      return 'Đang gửi';
    case 'FAILED':
      return message.errorCode === 'FORBIDDEN' || message.errorCode === 'HTTP_403'
        ? 'Không thể gửi tin nhắn'
        : 'Chưa gửi được';
    default:
      return 'Đã gửi';
  }
}
