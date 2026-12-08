package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.mapper.ChatMessageMapper;
import com.chosinhvien.backend.messaging.repository.ChatMessageQueryRepository;
import com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đọc message để phục vụ lịch sử và đồng bộ. Các API theo account phải kiểm tra quyền;
 * byId chỉ dùng nội bộ sau khi caller đã xác thực quyền hoặc vừa tạo message.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MessageQueryServiceImpl implements MessageQueryService {
    private final ChatMessageQueryRepository messageQueryRepository;
    private final ConversationAccessService accessService;
    private final ChatMessageMapper messageMapper;

    @Override
    public ChatMessageResponse byId(UUID messageId) {
        return messageMapper.toResponse(messageQueryRepository.byId(messageId)
                .orElseThrow(() -> new ChatCommandException(ChatErrorCode.FORBIDDEN)));
    }

    @Override
    public List<ChatMessageResponse> page(UUID accountId, UUID conversationId, long cursor, int limit, boolean forward) {
        // Kiểm tra quyền ở service trước khi gọi truy vấn phân trang của repository.
        accessService.requireMember(accountId, conversationId, false);
        PageRequest page = PageRequest.of(0, Math.min(Math.max(limit, 1), 101));
        List<ChatMessageProjection> rows = forward
                ? messageQueryRepository.findAfter(conversationId, cursor, page)
                : messageQueryRepository.findBefore(conversationId, cursor, page);
        return rows.stream().map(messageMapper::toResponse).toList();
    }

    @Override
    public List<ChatMessageResponse> snapshots(UUID accountId, List<UUID> messageIds) {
        // Giới hạn số ID trong một request để query IN không tăng tài nguyên không giới hạn.
        if (messageIds == null || messageIds.size() > 100 || messageIds.stream().anyMatch(Objects::isNull)) {
            throw new ChatCommandException(ChatErrorCode.INVALID_MESSAGE_IDS);
        }
        // Tránh IN rỗng; loại ID lặp trước khi chuyển danh sách tham số cho JPA.
        if (messageIds.isEmpty()) return List.of();
        List<ChatMessageProjection> rows = messageQueryRepository.authorizedSnapshots(
                accountId, messageIds.stream().distinct().toList());
        // Không trả một phần batch nếu trong đó có ID không tồn tại hoặc không thuộc quyền.
        // So với số ID phân biệt để request lặp cùng ID không bị hiểu nhầm là thiếu dữ liệu.
        if (rows.size() != messageIds.stream().distinct().count()) throw new ChatCommandException(ChatErrorCode.FORBIDDEN);
        return rows.stream().map(messageMapper::toResponse).toList();
    }
}
