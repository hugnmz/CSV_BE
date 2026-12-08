package com.chosinhvien.backend.messaging.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.messaging.dto.request.CreateConversationRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatCapabilitiesResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import com.chosinhvien.backend.messaging.service.ChatService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatRestController {

    private final ChatService chatService;

    @GetMapping("/capabilities")
    public ResponseEntity<ApiResponse<ChatCapabilitiesResponse>> capabilities() {
        return ResponseBuilder.ok(chatService.capabilities());
    }

    @PostMapping("/conversations")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<ConversationResponse>> getOrCreateConversation(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateConversationRequest request) {
        return ResponseBuilder.created(chatService.getOrCreateConversation(principal, request));
    }

    @GetMapping("/conversations")
    public ResponseEntity<ApiResponse<List<ConversationResponse>>> getUserConversations(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseBuilder.ok(chatService.getUserConversations(principal));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public ResponseEntity<ApiResponse<CursorPageResponse<ChatMessageResponse>>> getMessages(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID conversationId,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "30") int limit) {

        CursorPageResponse<ChatMessageResponse> response =
                chatService.getConversationMessages(principal, conversationId, cursor, limit);
        return ResponseBuilder.ok(response);
    }
}
