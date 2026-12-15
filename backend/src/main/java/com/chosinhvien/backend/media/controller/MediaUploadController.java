package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.dto.request.BatchInitMediaUploadRequest;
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

import java.util.List;
import java.util.UUID;

/**
 * Controller chính của pipeline Direct Upload: init đơn/batch (kèm POST credentials), confirm (200 READY / 202 PROCESSING), status và cancel.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/media")
@PreAuthorize("isAuthenticated()")
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Tag(name = "3. Media Upload Pipeline", description = "Khởi tạo, xác nhận và theo dõi trạng thái xử lý media/file")
public class MediaUploadController {

    private final MediaUploadService mediaUploadService;

    // Khởi tạo đơn lẻ kèm nhúng sẵn POST credentials
    @PostMapping("/init-upload")
    public ResponseEntity<ApiResponse<MediaUploadStatusResponse>> init(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody InitMediaUploadRequest request) {
        return ResponseBuilder.created(mediaUploadService.init(currentUser.getId(), request));
    }

    // Khởi tạo theo lô tối đa 15 tệp trong 1 request + 1 DB transaction, trả luôn POST credentials
    @PostMapping("/init-uploads")
    public ResponseEntity<ApiResponse<List<MediaUploadStatusResponse>>> initBatch(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody BatchInitMediaUploadRequest request) {
        return ResponseBuilder.created(mediaUploadService.initBatch(currentUser.getId(), request.items()));
    }

    // Gia hạn POST Policy / thông số phiên multipart nếu cần
    @PostMapping("/{id}/upload-credentials")
    public ResponseEntity<ApiResponse<UploadCredentialsResponse>> credentials(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        return ResponseBuilder.ok(mediaUploadService.credentials(currentUser.getId(), id));
    }

    // Xác nhận object trên quarantine: trả 200 OK (READY) ngay cho IMAGE/FILE, 202 Accepted cho VIDEO
    @PostMapping("/{id}/confirm")
    public ResponseEntity<ApiResponse<MediaUploadStatusResponse>> confirm(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        MediaUploadStatusResponse result = mediaUploadService.confirm(currentUser.getId(), id);
        if (result.status() == UploadStatus.READY) {
            return ResponseBuilder.ok(result);
        }
        return ResponseBuilder.accepted(result);
    }

    @GetMapping("/{id}/status")
    public ResponseEntity<ApiResponse<MediaUploadStatusResponse>> status(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        return ResponseBuilder.ok(mediaUploadService.status(currentUser.getId(), id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancel(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        mediaUploadService.cancel(currentUser.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
