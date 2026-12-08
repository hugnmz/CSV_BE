package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.entity.ChatEventOutbox;
import com.chosinhvien.backend.messaging.repository.ChatEventOutboxRepository;
import com.chosinhvien.backend.messaging.service.ChatEventDispatchService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import com.chosinhvien.backend.messaging.service.ChatNotificationSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatEventDispatchServiceImpl implements ChatEventDispatchService {
    private final ChatEventOutboxRepository outboxRepository;
    private final ChatNotificationSender notifications;

    @Override
    @Transactional(timeout = 10)
    public void dispatchBatch() {
        // Khóa tối đa một batch bằng SKIP LOCKED để các dispatcher không xử lý cùng hàng
        // trong cùng thời điểm. Các hàng chưa commit từ nghiệp vụ gửi tin chưa thể được đọc.
        for (ChatEventOutbox event : outboxRepository.findDueForUpdate(50)) {
            try {
                // Broker chấp nhận sự kiện không đồng nghĩa thiết bị đã nhận/đọc tin.
                // Việc xác nhận ở thiết bị được thực hiện riêng qua ReceiptService.
                notifications.send(event.getRecipientId(), event.getDestination(), event.getPayload());
                // Xóa sau khi gửi thành công. Nếu crash sau gửi nhưng trước commit/xóa,
                // sự kiện có thể được phát lại; phía client phải gộp theo identity của message.
                outboxRepository.delete(event);
            } catch (MessagingException ex) {
                // Lỗi transport tạm thời: giữ sự kiện và tăng khoảng chờ, tối đa 60 giây.
                // Không xóa event chỉ vì lần phát hiện tại thất bại.
                int delay = Math.min(60, 1 << Math.min(event.getAttempts(), 6));
                // Entity trả từ repository đang được JPA quản lý: dirty checking ghi thay đổi
                // khi commit, không cần gọi update SQL hoặc mở transaction riêng.
                event.setAttempts(Math.min(event.getAttempts(), 999_999) + 1);
                event.setNextAttemptAt(Instant.now().plusSeconds(delay));
                log.warn("Chat notification {} deferred", event.getId());
            }
        }
    }
}
