package com.chosinhvien.backend.common.logging;

import org.slf4j.MDC;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;

@Component
public class WebSocketMdcInterceptor implements ExecutorChannelInterceptor {

    @Override
    public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor != null) {
            // 1. Lấy hoặc tự sinh Correlation ID cho mỗi frame STOMP gửi lên
            String correlationId = accessor.getFirstNativeHeader("X-Correlation-ID");
            if (correlationId == null || correlationId.isBlank()) {
                correlationId = "ws-" + UUID.randomUUID().toString().substring(0, 8);
            }
            MDC.put("correlationId", correlationId);

            // 2. Lấy userId từ Principal đã xác thực lúc CONNECT WebSocket
            Principal user = accessor.getUser();
            if (user != null) {
                MDC.put("userId", user.getName()); // Hoặc trích xuất ID từ Custom Principal của bạn
            }
        }
        return message;
    }

    @Override
    public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
        // Dọn sạch MDC của luồng boundChannel-XX sau khi xử lý xong tin nhắn
        MDC.clear();
    }
}