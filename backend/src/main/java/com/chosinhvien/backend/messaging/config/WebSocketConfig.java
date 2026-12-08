package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.common.logging.WebSocketMdcInterceptor;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig
        implements WebSocketMessageBrokerConfigurer {

    private final JwtChannelInterceptor jwtChannelInterceptor;
    private final WebSocketMdcInterceptor webSocketMdcInterceptor;
    private final ChatSocketRegistry sockets;

    @Value("${app.chat.allowed-origins}")
    private String allowedOrigins;

    @Bean
    public ThreadPoolTaskScheduler chatHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler =
                new ThreadPoolTaskScheduler();

        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("chat-heartbeat-");
        scheduler.setRemoveOnCancelPolicy(true);

        return scheduler;
    }

    @Override
    public void configureMessageBroker(
            MessageBrokerRegistry registry
    ) {

        // đinh tuyến tin nhắn trong RAM, đẩy tin nhắn tới các kênh bắt đầu bằng queue
        registry.enableSimpleBroker("/queue")
                .setTaskScheduler(chatHeartbeatScheduler())
                .setHeartbeatValue(new long[]{10_000, 10_000});

        // các gói tin gửi lên có prefix app dc định tuyến vào @MessageMapping
        registry.setApplicationDestinationPrefixes("/app");

        // cho phép gửi tin nhắn riêng từng user
        registry.setUserDestinationPrefix("/user");

        // đúng thứ tự tin nhắn
        registry.setPreservePublishOrder(true);
    }


    @Override
    public void registerStompEndpoints(
            StompEndpointRegistry registry
    ) {
        // SUBSCRIBE phải hoàn tất trước REGISTER/SIGNAL của cùng phiên.
        registry.setPreserveReceiveOrder(true);
        String[] origins = Arrays.stream(
                        allowedOrigins.split(",")
                )
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toArray(String[]::new);

        if (origins.length == 0 ||
                Arrays.stream(origins)
                        .anyMatch(value -> value.contains("*"))) {
            throw new IllegalStateException(
                    "Chat requires explicit allowed origins"
            );
        }

        // Frontend hiện sử dụng native WebSocket, không dùng SockJS.
        registry.addEndpoint("/ws")
                .setAllowedOrigins(origins);
    }


    // chặn interceptor khi stomp gửi lên
    @Override
    public void configureClientInboundChannel(
            ChannelRegistration registration
    ) {
        registration.interceptors(
                jwtChannelInterceptor,
                webSocketMdcInterceptor
        );
    }

    @Override
    public void configureWebSocketTransport(
            WebSocketTransportRegistration registration
    ) {
        registration
                .addDecoratorFactory(sockets::decorate)
                .setMessageSizeLimit(64 * 1024)
                .setSendBufferSizeLimit(256 * 1024)
                .setSendTimeLimit(10_000)
                .setTimeToFirstMessage(10_000);
    }

    @Override public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(new org.springframework.messaging.support.ChannelInterceptor() {
            @Override public org.springframework.messaging.Message<?> preSend(org.springframework.messaging.Message<?> message,
                    org.springframework.messaging.MessageChannel channel) { return sockets.outbound(message); }
        });
    }
}
