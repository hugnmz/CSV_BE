package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.dto.response.MediaUploadStatusResponse;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;
import com.chosinhvien.backend.media.service.MediaUploadService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Controller chính của pipeline Direct Upload: init, cấp/gia hạn credentials, confirm (202), status và cancel.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/media")
@PreAuthorize("isAuthenticated()")
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Tag(name = "3. Media Upload Pipeline", description = "Khởi tạo, xác nhận và theo dõi trạng thái xử lý media/file")
public class MediaUploadController {

    private final MediaUploadService mediaUploadService;

    // Khởi tạo upload (POST Policy <= 10 MiB hoặc Multipart > 10 MiB) kèm giữ chỗ quota nguyên tử
    @PostMapping("/init-upload")
    public ResponseEntity<ApiResponse<MediaUploadStatusResponse>> init(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody InitMediaUploadRequest request) {
        return ResponseBuilder.created(mediaUploadService.init(currentUser.getId(), request));
    }

    // Cấp hoặc gia hạn POST Policy / thông số phiên multipart cho upload đang PENDING_UPLOAD
    @PostMapping("/{id}/upload-credentials")
    public ResponseEntity<ApiResponse<UploadCredentialsResponse>> credentials(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        return ResponseBuilder.ok(mediaUploadService.credentials(currentUser.getId(), id));
    }

    // Xác nhận tệp đã lên MinIO quarantine, tạo job + outbox và trả về 202 Accepted ngay lập tức
    @PostMapping("/{id}/confirm")
    public ResponseEntity<ApiResponse<MediaUploadStatusResponse>> confirm(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        return ResponseBuilder.accepted(mediaUploadService.confirm(currentUser.getId(), id));
    }

    // Lấy trạng thái kiểm dịch / chuyển mã hiện tại của media
    @GetMapping("/{id}/status")
    public ResponseEntity<ApiResponse<MediaUploadStatusResponse>> status(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        return ResponseBuilder.ok(mediaUploadService.status(currentUser.getId(), id));
    }

    // Hủy media chưa binding (trả 409 nếu đã gắn bài đăng hoặc tin nhắn)
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancel(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        mediaUploadService.cancel(currentUser.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
