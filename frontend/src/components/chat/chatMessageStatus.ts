import type { ChatViewMessage } from '../../types/chat.types';

export function chatMessageStatus(message: ChatViewMessage): string {
  if (message.persistence === 'persisted' || message.sendState === 'PERSISTED' || message.sendState === 'SENT') {
    return 'Đã gửi ✓';
  }

  switch (message.sendState) {
    case 'QUEUED':
      return 'Đang chờ mạng';
    case 'SENDING':
      return 'Đang gửi…';
    case 'PEER_RECEIVED':
      return 'P2P tức thời';
    case 'FAILED':
      return message.errorCode === 'FORBIDDEN' || message.errorCode === 'HTTP_403'
        ? 'Không có quyền gửi'
        : 'Chưa gửi được';
    default:
      return 'Đã gửi ✓';
  }
}
