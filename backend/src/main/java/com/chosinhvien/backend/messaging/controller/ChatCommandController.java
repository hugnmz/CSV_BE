package com.chosinhvien.backend.messaging.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.ChatBatchSendRequest;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatIngestResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatSyncResponse;
import com.chosinhvien.backend.messaging.service.ChatIngestService;
import com.chosinhvien.backend.messaging.service.ChatSyncService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatCommandController {
    private final ChatIngestService ingestService;
    private final ChatSyncService syncService;

    @PostMapping("/messages")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<ChatIngestResponse>> send(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChatMessageSendRequest request
    ) {
        return ResponseBuilder.ok(ingestService.ingest(principal, List.of(request)));
    }

    @PostMapping("/messages/batch")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<ChatIngestResponse>> sendBatch(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChatBatchSendRequest request
    ) {
        return ResponseBuilder.ok(ingestService.ingest(principal, request.messages()));
    }

    @GetMapping("/conversations/{conversationId}/sync")
    public ResponseEntity<ApiResponse<ChatSyncResponse>> sync(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID conversationId,
            @RequestParam(defaultValue = "0") long afterSequence
    ) {
        return ResponseBuilder.ok(syncService.catchUp(principal.getId(), conversationId, afterSequence));
    }

    @GetMapping("/inbox")
    public ResponseEntity<ApiResponse<List<ChatInboxResponse>>> inbox(
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseBuilder.ok(syncService.inbox(principal.getId()));
    }
}
