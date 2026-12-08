package com.chosinhvien.backend.messaging.controller;

import com.chosinhvien.backend.common.exception.UnauthorizedException;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.request.MarkReadRequest;
import com.chosinhvien.backend.messaging.service.ChatService;
import jakarta.validation.Valid;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

@Slf4j
@Controller
@RequiredArgsConstructor
public class ChatWebSocketController {

    private final ChatService chatService;

    @MessageMapping("/chat.send")
    public void handleSendMessage(
            Principal principal,
            @Valid @Payload ChatMessageSendRequest request
    ) {
        UserPrincipal userPrincipal =
                extractUserPrincipal(principal);

        chatService.sendMessage(userPrincipal, request);
    }
    @MessageMapping("/chat.read")
    public void handleMarkRead(
            Principal principal,
            @Valid @Payload MarkReadRequest request) {
        UserPrincipal userPrincipal = extractUserPrincipal(principal);
        chatService.markAsRead(userPrincipal, request);
    }

    private UserPrincipal extractUserPrincipal(Principal principal) {
        if (principal instanceof Authentication auth && auth.getPrincipal() instanceof UserPrincipal up) {
            return up;
        }
        if (principal instanceof UserPrincipal up) {
            return up;
        }
        log.warn("STOMP frame thiếu thông tin xác thực Principal: {}", principal);
        throw new UnauthorizedException("Phiên kết nối WebSocket chưa được xác thực");
    }
}