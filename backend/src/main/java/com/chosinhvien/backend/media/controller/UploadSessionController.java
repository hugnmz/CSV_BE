package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.response.UploadSessionResponse;
import com.chosinhvien.backend.media.service.UploadSessionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Controller quản lý phiên soạn thảo (Upload Session) cho bài đăng và chat.
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Tag(name = "3. Media Upload Sessions", description = "Tạo, gia hạn heartbeat và hủy phiên upload")
public class UploadSessionController {

    private final UploadSessionService uploadSessionService;

    // Tạo phiên upload cho form tạo/sửa bài đăng
    @PostMapping("/api/v1/media/upload-sessions")
    public ResponseEntity<ApiResponse<UploadSessionResponse>> createListingSession(
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ResponseBuilder.created(uploadSessionService.createListingSession(currentUser.getId()));
    }

    // Tạo phiên upload gắn cố định với một cuộc trò chuyện chat (có kiểm tra quyền CHAT_SEND)
    @PostMapping("/api/v1/chat/conversations/{conversationId}/upload-sessions")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<UploadSessionResponse>> createChatSession(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID conversationId) {
        return ResponseBuilder.created(
                uploadSessionService.createChatSession(currentUser.getId(), conversationId));
    }

    // Gia hạn phiên upload khi tab trình duyệt vẫn đang mở (đề xuất gọi mỗi 60 giây)
    @PostMapping("/api/v1/media/upload-sessions/{id}/heartbeat")
    public ResponseEntity<Void> heartbeat(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        uploadSessionService.heartbeat(currentUser.getId(), id);
        return ResponseEntity.noContent().build();
    }

    // Đóng phiên và đánh dấu hủy toàn bộ media chưa binding (lũy đẳng)
    @DeleteMapping("/api/v1/media/upload-sessions/{id}")
    public ResponseEntity<Void> cancel(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        uploadSessionService.cancel(currentUser.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
