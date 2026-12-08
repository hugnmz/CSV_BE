import type { ChatViewMessage } from '../../types/chat.types';

export function chatMessageStatus(message: ChatViewMessage): string {
  if (message.readAt) return 'Đã đọc';
  if (message.receivedAt) return 'Đã nhận';
  if (message.persistence === 'persisted') return 'Đã lưu trên máy chủ';

  switch (message.sendState) {
    case 'PEER_PENDING': return 'Nhận qua WebRTC, chờ máy chủ xác nhận';
    case 'PERSISTED': return 'Đã lưu trên máy chủ';
    case 'QUEUED': return 'Đang chờ gửi';
    case 'SENDING': return 'Đang gửi…';
    case 'UNKNOWN': return 'Chưa rõ kết quả';
    case 'SERVER_ACCEPTED': return 'Máy chủ đã tiếp nhận';
    case 'FAILED':
      return message.errorCode === 'FORBIDDEN' || message.errorCode === 'HTTP_403'
        ? 'Bạn không còn quyền gửi tin trong hội thoại này'
        : 'Không gửi được';
    default: return 'Trong lịch sử';
  }
}
