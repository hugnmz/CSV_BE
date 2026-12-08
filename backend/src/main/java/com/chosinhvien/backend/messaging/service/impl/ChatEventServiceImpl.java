package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.entity.ChatEventOutbox;
import com.chosinhvien.backend.messaging.repository.ChatEventOutboxRepository;
import com.chosinhvien.backend.messaging.service.ChatEventService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChatEventServiceImpl implements ChatEventService {
    private final ChatEventOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(UUID recipientId, String destination, Object event) {
        // Propagation.MANDATORY buộc lời gọi này thuộc transaction ghi message/receipt.
        // Nhờ vậy không có trường hợp lưu message thành công nhưng quên lưu sự kiện cần phát.
        try {
            Instant now = Instant.now();
            ChatEventOutbox outbox = ChatEventOutbox.builder().recipientId(recipientId)
                    .destination(destination).payload(objectMapper.writeValueAsString(event))
                    .attempts(0).nextAttemptAt(now).createdAt(now).build();
            outboxRepository.save(outbox);
        // Không nuốt lỗi serialize: phải rollback cả nghiệp vụ nếu không tạo được event hợp lệ.
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize chat event", ex);
        }
    }
}
