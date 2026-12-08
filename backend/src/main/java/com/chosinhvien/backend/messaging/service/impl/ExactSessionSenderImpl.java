package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.service.ExactSessionSender;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.*;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.UUID;
/**
 * Adapter riêng cho simple broker của project hiện tại.
 *
 * Không gửi theo username rồi kỳ vọng header session luôn ngăn broadcast.
 * Resolve một đích session cụ thể, sau đó gửi trực tiếp vào đích đã resolve.
 */
@Service
@ConditionalOnProperty(
        name = "app.chat.peer.enabled",
        havingValue = "true"
)
public class ExactSessionSenderImpl implements ExactSessionSender {

    private static final String SIGNAL_QUEUE =
            "/queue/webrtc-signals";
    private final SimpMessagingTemplate messagingTemplate;
    private final SimpUserRegistry userRegistry;
    private final DefaultUserDestinationResolver resolver;

    public ExactSessionSenderImpl(
            SimpMessagingTemplate messagingTemplate,
            SimpUserRegistry userRegistry
    ) {
        this.messagingTemplate = messagingTemplate;
        this.userRegistry = userRegistry;

        this.resolver =
                new DefaultUserDestinationResolver(userRegistry);
    }

    @Override
    public Result send(UUID targetAccountId, String targetStompSessionId, Object payload) {
        if(targetAccountId == null || targetStompSessionId == null
                || targetStompSessionId.isBlank() || payload == null){
            throw new IllegalArgumentException(
                    "Missing exact-session target or payload"
            );
        }

        // mapping account -> Stomp session
        SimpUser user = userRegistry.getUser(targetAccountId.toString());

        if(user == null ){
            return Result.TARGET_SESSION_GONE;
        }

        SimpSession session = user.getSession(targetStompSessionId);

        if(session == null){
            return Result.TARGET_SESSION_GONE;
        }

        // khi user của destination trùng với simpSessionId -> resolver chọn chính session đó, ko lookup toàn bộ các session của username

        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);

        accessor.setSessionId(targetStompSessionId);
        accessor.setDestination("/user/" + targetStompSessionId + SIGNAL_QUEUE);

        Message<byte[]> routingMessage = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        // dich ra đích gửi
        UserDestinationResult resolved = resolver.resolveDestination(routingMessage);

        if(resolved == null) return Result.TARGET_SESSION_GONE;

        Set<String> destinations =
                resolved.getTargetDestinations();


        if(destinations.size() != 1) throw new IllegalStateException(
                "Exact-session resolution must produce one destination"
        );

        String destination =
                destinations.iterator().next();

        // gửi vào đích broker đã đc resolve(ko dc resolve lại nếu bị drop)

        try{
            messagingTemplate.convertAndSend( destination, payload);

            return Result.ACCEPTED; //  accepted ko có nghĩa là RTC connected, user vẫn cần timeout cho offer/answer và check status
        }catch (MessagingException exception) {
            return Result.TARGET_SESSION_GONE;
        }
    }
}
