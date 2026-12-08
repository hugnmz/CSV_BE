package com.chosinhvien.backend.media.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.request.CompleteMultipartRequest;
import com.chosinhvien.backend.media.dto.request.PartUrlsRequest;
import com.chosinhvien.backend.media.dto.response.MultipartStatusResponse;
import com.chosinhvien.backend.media.dto.response.PartUrlsResponse;
import com.chosinhvien.backend.media.service.MultipartUploadService;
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
 * Controller riêng cho các thao tác S3 Multipart Upload (file > 10 MiB): cấp URL theo lô part, đối soát, hoàn tất và hủy.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/media/{id}/multipart")
@PreAuthorize("isAuthenticated()")
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Tag(name = "3. Media Multipart Upload", description = "Quản lý tải lên phân mảnh (multipart) cho file lớn > 10 MiB")
public class MultipartUploadController {

    private final MultipartUploadService multipartUploadService;

    // Cấp danh sách presigned PUT URL cho lô part được yêu cầu
    @PostMapping("/part-urls")
    public ResponseEntity<ApiResponse<PartUrlsResponse>> partUrls(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody PartUrlsRequest request) {
        return ResponseBuilder.ok(multipartUploadService.partUrls(currentUser.getId(), id, request));
    }

    // Đối soát danh sách part đã tải thành công trên MinIO khi client mất mạng cần resume
    @GetMapping("/parts")
    public ResponseEntity<ApiResponse<MultipartStatusResponse>> parts(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        return ResponseBuilder.ok(multipartUploadService.parts(currentUser.getId(), id));
    }

    // Hoàn tất ghép các part thành tệp hoàn chỉnh trên quarantine (lũy đẳng)
    @PostMapping("/complete")
    public ResponseEntity<ApiResponse<Void>> complete(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody CompleteMultipartRequest request) {
        multipartUploadService.complete(currentUser.getId(), id, request);
        return ResponseBuilder.ok(null);
    }

    // Hủy phiên multipart chưa binding
    @PostMapping("/abort")
    public ResponseEntity<Void> abort(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable UUID id) {
        multipartUploadService.abort(currentUser.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
