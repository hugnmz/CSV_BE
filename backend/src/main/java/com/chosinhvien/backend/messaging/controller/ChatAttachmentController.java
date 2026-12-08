package com.chosinhvien.backend.messaging.controller;

import com.chosinhvien.backend.common.http.*;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import com.chosinhvien.backend.messaging.service.ChatAttachmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController @RequestMapping("/api/v1/chat") @RequiredArgsConstructor
@PreAuthorize("hasAuthority('CHAT_SEND')")
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentController {
    private final ChatAttachmentService attachments;

    @PostMapping("/conversations/{conversation}/attachments")
    public ResponseEntity<ApiResponse<ChatAttachmentResponse>> create(@AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID conversation, @Valid @RequestBody ChatAttachmentCreateRequest request) {
        return noStore(attachments.create(user.getId(), conversation, request));
    }
    @GetMapping("/attachments/{id}")
    public ResponseEntity<ApiResponse<ChatAttachmentResponse>> get(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id) {
        return noStore(attachments.get(user.getId(), id));
    }
    @PostMapping(value = "/attachments/{id}/content", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ChatAttachmentResponse>> upload(@AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID id, @RequestParam("file") MultipartFile file) throws IOException {
        try (var input = file.getInputStream()) { return noStore(attachments.upload(user.getId(), id, input)); }
    }
    @DeleteMapping("/attachments/{id}")
    public ResponseEntity<ApiResponse<ChatAttachmentResponse>> cancel(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id) {
        return noStore(attachments.cancel(user.getId(), id));
    }
    @GetMapping("/attachments/{id}/content")
    public ResponseEntity<InputStreamResource> download(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id) {
        var download = attachments.download(user.getId(), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(download.attachment().filename(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM).contentLength(download.attachment().sizeBytes())
                .body(new InputStreamResource(download.content()));
    }
    private <T> ResponseEntity<ApiResponse<T>> noStore(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ResponseBuilder.ok(value).getBody());
    }
}
