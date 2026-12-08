package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.common.ChatMessageValidator;
import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatSyncResponse;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.mapper.ChatMessageMapper;
import com.chosinhvien.backend.messaging.repository.ChatInboxRepository;
import com.chosinhvien.backend.messaging.service.ChatSyncService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Điều phối dữ liệu bù sau mất mạng: tin mới theo sequence, unread và snapshot receipt.
 * Lớp này điều phối repository JPA và query service, không chứa truy vấn dữ liệu trực tiếp.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatSyncServiceImpl implements ChatSyncService {
    private final ChatInboxRepository inboxRepository;
    private final MessageQueryService queryService;
    private final ChatMessageMapper messageMapper;

    @Override
    public ChatSyncResponse catchUp(UUID accountId, UUID conversationId, long afterSequence) {
        // Cursor là sequence cuối đã đồng bộ đầy đủ, phải nằm trong miền số nguyên an toàn
        if (afterSequence < 0 || afterSequence > ChatMessageValidator.MAX_SAFE_SEQUENCE) {
            throw new ChatCommandException(ChatErrorCode.INVALID_CURSOR);
        }
        // Lấy dư một bản ghi để xác định còn trang tiếp theo mà không cần COUNT toàn lịch sử.
        // queryService kiểm tra quyền hội thoại; repository trả thứ tự sequence tăng dần.
        List<ChatMessageResponse> rows = queryService.page(accountId, conversationId, afterSequence, 101, true);
        List<ChatMessageResponse> page = rows.size() > 100 ? rows.subList(0, 100) : rows;
        return new ChatSyncResponse(page, page.isEmpty() ? afterSequence : page.getLast().sequenceNumber(), rows.size() > 100);
    }

    @Override
    public List<ChatInboxResponse> inbox(UUID accountId) {
        // Unread do server tính theo tin của đối phương nằm sau watermark đã đọc.
        // Frontend nhận lại số chính thức thay vì cộng mỗi khi có event, tránh đếm trùng.
        return inboxRepository.findByAccount(accountId).stream().map(messageMapper::toInboxResponse).toList();
    }

    @Override
    public List<ChatMessageResponse> snapshots(UUID accountId, List<UUID> messageIds) {
        // Receipt của tin cũ có thể thay đổi dù không có message mới.
        // Snapshot bổ sung trạng thái đó; queryService giới hạn batch và kiểm tra quyền từng ID.
        return queryService.snapshots(accountId, messageIds);
    }
}
