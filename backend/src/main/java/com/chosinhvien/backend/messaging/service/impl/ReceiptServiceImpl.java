package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.common.ReceiptType;
import com.chosinhvien.backend.messaging.config.ChatProperties;
import com.chosinhvien.backend.messaging.dto.request.ReceiptCommand;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ReceiptSnapshot;
import com.chosinhvien.backend.messaging.entity.ChatReadWatermark;
import com.chosinhvien.backend.messaging.entity.ChatReadWatermarkId;
import com.chosinhvien.backend.messaging.entity.ChatReceiptState;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.repository.ChatMessageQueryRepository;
import com.chosinhvien.backend.messaging.repository.ChatReadWatermarkRepository;
import com.chosinhvien.backend.messaging.repository.ChatReceiptStateRepository;
import com.chosinhvien.backend.messaging.service.ChatEventService;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import com.chosinhvien.backend.messaging.service.ReceiptService;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xử lý xác nhận nhận/đọc của phase 3. Chỉ phía nhận tin hợp lệ được xác nhận;
 * receipt và sự kiện thông báo được ghi nguyên tử trong cùng transaction.
 */
@Service
@RequiredArgsConstructor
public class ReceiptServiceImpl implements ReceiptService {
    private final ChatMessageQueryRepository messageQueryRepository;
    private final ChatReceiptStateRepository receiptRepository;
    private final ChatReadWatermarkRepository watermarkRepository;
    private final ConversationAccessService accessService;
    private final MessageQueryService queryService;
    private final ChatEventService eventService;
    private final ChatProperties properties;

    @Override
    @Transactional(timeout = 10)
    public ReceiptSnapshot acknowledge(UUID accountId, ReceiptCommand command) {
        // Chỉ xử lý receipt mới sau khi hệ thống đã chuyển sang chế độ lưu bền vững.
        // Receipt DELIVERED của cơ chế cũ không đủ chứng minh thiết bị người nhận đã lưu tin.
        if (!properties.isDurableEnabled()) throw new ChatCommandException(ChatErrorCode.DURABLE_UNAVAILABLE);
        // Tìm hội thoại của message, kiểm tra thành viên và khóa hội thoại.
        // Khóa này giúp cập nhật receipt/watermark nhất quán với các thao tác cùng hội thoại.
        UUID conversationId = messageQueryRepository.findConversationId(command.messageId())
                .orElseThrow(() -> new ChatCommandException(ChatErrorCode.FORBIDDEN));
        UUID senderId = accessService.partner(accountId, conversationId, true);
        ChatMessageResponse message = queryService.byId(command.messageId());
        // Người xác nhận phải là phía nhận tin. Thành viên không được tự xác nhận tin mình gửi;
        // người ngoài hội thoại đã bị accessService từ chối ở bước trước.
        if (!message.senderId().equals(senderId)) throw new ChatCommandException(ChatErrorCode.FORBIDDEN);
        // Khóa hội thoại đã lấy ở trên bảo vệ cả receipt/watermark chưa tồn tại.
        // Dùng thời gian server; READ bao hàm RECEIVED. Giữ thời điểm xác nhận đầu tiên,
        // kể cả khi thiết bị retry hoặc RECEIVED đến muộn sau READ.
        Instant now = Instant.now();
        ChatReceiptState receipt = receiptRepository.findById(command.messageId())
                .orElseGet(() -> ChatReceiptState.builder().messageId(command.messageId())
                        .recipientId(accountId).receivedAt(now).build());
        boolean read = command.type() == ReceiptType.READ;
        if (read && receipt.getReadAt() == null) receipt.setReadAt(now);
        receiptRepository.save(receipt);

        // Watermark thuộc tài khoản trong hội thoại, dùng chung cho nhiều thiết bị.
        // Chỉ ghi khi sequence tăng; request cũ không kéo mốc đọc hay thời điểm đọc lùi lại.
        ChatReadWatermarkId watermarkId = new ChatReadWatermarkId(conversationId, accountId);
        ChatReadWatermark watermark = watermarkRepository.findById(watermarkId).orElse(null);
        if (read && (watermark == null || watermark.getSequenceNumber() < message.sequenceNumber())) {
            if (watermark == null) watermark = ChatReadWatermark.builder().id(watermarkId).build();
            watermark.setSequenceNumber(message.sequenceNumber());
            watermark.setReadAt(now);
            watermarkRepository.save(watermark);
        }
        long readSequence = watermark == null ? 0L : watermark.getSequenceNumber();
        // Flush trước khi đọc projection để response nhìn thấy đầy đủ thay đổi vừa ghi.
        // Flush không commit; lỗi outbox vẫn rollback receipt và watermark cùng nhau.
        receiptRepository.flush();
        // Đọc lại trạng thái hiệu lực sau cập nhật để response và sự kiện dùng cùng dữ liệu.
        ChatMessageResponse current = queryService.byId(command.messageId());
        ReceiptSnapshot result = new ReceiptSnapshot(command.messageId(), conversationId, accountId, current.receivedAt(),
                current.readAt(), readSequence);
        // Thông báo cho cả người gửi và các phiên của người nhận qua outbox cùng transaction.
        eventService.enqueue(senderId, "/queue/receipts", result);
        eventService.enqueue(accountId, "/queue/receipts", result);
        return result;
    }
}
