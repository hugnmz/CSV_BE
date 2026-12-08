package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.dto.request.LegacyChatImportRequest;
import com.chosinhvien.backend.messaging.repository.ConversationRepository;
import com.chosinhvien.backend.messaging.repository.MessageReceiptRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.LegacyChatImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ranh giới transaction khi nhập một record từ Redis stream cũ. Worker chỉ được
 * ACK record sau khi lời gọi qua Spring proxy của service này hoàn tất commit.
 */
@Service
@RequiredArgsConstructor
public class LegacyChatImportServiceImpl implements LegacyChatImportService {
    private final MessageRepository messageRepository;
    private final MessageReceiptRepository receiptRepository;
    private final ConversationRepository conversationRepository;

    @Override
    @Transactional(timeout = 10)
    public void importMessage(LegacyChatImportRequest request) {
        // Ba thay đổi thuộc một transaction: lỗi bất kỳ bước nào đều rollback toàn bộ.
        // Chỉ dùng cho giai đoạn drain writer cũ trước cutover; trigger tiếp tục chặn import muộn.
        messageRepository.importLegacy(request.messageId(), request.conversationId(), request.senderId(),
                request.content(), request.sequence(), request.createdAt());
        receiptRepository.importLegacy(request.messageId(), request.recipientId(), request.createdAt());
        conversationRepository.advanceLegacyUpdatedAt(request.conversationId(), request.createdAt());
    }
}
