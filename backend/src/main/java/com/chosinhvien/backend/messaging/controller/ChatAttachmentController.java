package com.chosinhvien.backend.messaging.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.response.PresignedDownloadUrlResponse;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import com.chosinhvien.backend.messaging.service.ChatAttachmentService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('CHAT_SEND')")
public class ChatAttachmentController {

    private final ChatAttachmentService attachments;

    @PostMapping("/conversations/{conversation}/attachments")
    public ResponseEntity<ApiResponse<ChatAttachmentResponse>> create(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID conversation,
            @Valid @RequestBody ChatAttachmentCreateRequest request
    ) {
        return noStore(attachments.create(user.getId(), conversation, request));
    }

    @GetMapping("/attachments/{id}")
    public ResponseEntity<ApiResponse<ChatAttachmentResponse>> get(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID id
    ) {
        return noStore(attachments.get(user.getId(), id));
    }

    @GetMapping("/attachments/{id}/url")
    public ResponseEntity<ApiResponse<PresignedDownloadUrlResponse>> presignUrl(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID id,
            @RequestParam(name = "download", defaultValue = "false") boolean forceDownload
    ) {
        return noStore(attachments.presignUrl(user.getId(), id, forceDownload));
    }

    @DeleteMapping("/attachments/{id}")
    public ResponseEntity<ApiResponse<ChatAttachmentResponse>> cancel(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID id
    ) {
        return noStore(attachments.cancel(user.getId(), id));
    }

    private <T> ResponseEntity<ApiResponse<T>> noStore(T value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ResponseBuilder.ok(value).getBody());
    }
}
