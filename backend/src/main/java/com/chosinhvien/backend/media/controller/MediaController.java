package com.chosinhvien.backend.media.controller;


import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.request.CreateMediaUploadRequest;
import com.chosinhvien.backend.media.dto.response.CreateMediaUploadResponse;
import com.chosinhvien.backend.media.dto.response.MediaAssetResponse;
import com.chosinhvien.backend.media.service.MediaService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

// Chỉ kích hoạt controller MVP cũ khi pipeline media mới đang tắt (app.media.enabled=false)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/media")
@Slf4j
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "false", matchIfMissing = true)
@Tag(name = "3. Media Management", description = "Quản lý upload ảnh, video qua Presigned res & xác nhận trạng thái")
public class MediaController {

    private final MediaService mediaService;

    @PostMapping("/presigned-url")
    public ResponseEntity<ApiResponse<CreateMediaUploadResponse>> getPreAsginres(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody CreateMediaUploadRequest createMediaUploadRequest
            ){
        CreateMediaUploadResponse res = mediaService.createUpload(createMediaUploadRequest, currentUser.getId());
        return ResponseBuilder.ok(res);
    }

    @PostMapping("/{mediaId}/confirm")
    public ResponseEntity<ApiResponse<MediaAssetResponse>> confirmUpdate(
            @AuthenticationPrincipal UserPrincipal currUsr,
            @PathVariable UUID mediaId
    ){
        MediaAssetResponse response = mediaService.confirmUpdate(mediaId, currUsr);
        return ResponseBuilder.ok(response);
    }
}
