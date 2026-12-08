package com.chosinhvien.backend.messaging.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.request.ReceiptCommand;
import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatSyncResponse;
import com.chosinhvien.backend.messaging.dto.response.ReceiptSnapshot;
import com.chosinhvien.backend.messaging.service.ChatService;
import com.chosinhvien.backend.messaging.service.ChatSyncService;
import com.chosinhvien.backend.messaging.service.ReceiptService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API gửi tin, receipt và đồng bộ sau cutover. Controller chỉ nhận/validate request,
 * lấy Principal và trả envelope chung; quyền hội thoại và transaction nằm ở service.
 */
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.durable-enabled", havingValue = "true")
public class ChatCommandController {
    private final ChatService chatService;
    private final ReceiptService receiptService;
    private final ChatSyncService syncService;

    @PostMapping("/messages")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<ChatMessageResponse>> send(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody ChatMessageSendRequest request) {
        // Lấy người gửi từ Principal và chuyển DTO đã validate vào service.
        // ResponseBuilder giữ cùng envelope với các API khác; lỗi đi qua GlobalExceptionHandler.
        return ResponseBuilder.ok(chatService.sendMessage(principal, request));
    }

    @PostMapping("/receipts")
    public ResponseEntity<ApiResponse<ReceiptSnapshot>> receipt(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody ReceiptCommand request) {
        // account xác nhận lấy từ phiên đăng nhập; service sẽ kiểm tra đúng người nhận của message.
        return ResponseBuilder.ok(receiptService.acknowledge(principal.getId(), request));
    }

    @GetMapping("/conversations/{conversationId}/sync")
    public ResponseEntity<ApiResponse<ChatSyncResponse>> sync(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID conversationId,
            @RequestParam(defaultValue = "0") long afterSequence) {
        // afterSequence là mốc đã sync, không dùng chung ý nghĩa với cursor tải tin cũ (DESC).
        return ResponseBuilder.ok(syncService.catchUp(principal.getId(), conversationId, afterSequence));
    }

    @GetMapping("/inbox")
    public ResponseEntity<ApiResponse<List<ChatInboxResponse>>> inbox(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseBuilder.ok(syncService.inbox(principal.getId()));
    }

    @PostMapping("/snapshots")
    public ResponseEntity<ApiResponse<List<ChatMessageResponse>>> snapshots(
            @AuthenticationPrincipal UserPrincipal principal, @RequestBody List<UUID> messageIds) {
        return ResponseBuilder.ok(syncService.snapshots(principal.getId(), messageIds));
    }
}
