package com.chosinhvien.backend.messaging.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chosinhvien.backend.auth.common.UserStatus;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatIngestResponse;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.rabbit.ChatRabbitConfiguration;
import com.chosinhvien.backend.messaging.rabbit.ChatRabbitProperties;
import com.chosinhvien.backend.messaging.service.impl.ChatAttachmentStateService;
import com.chosinhvien.backend.messaging.service.impl.ChatIngestServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

@ExtendWith(MockitoExtension.class)
class ChatIngestServiceTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private ConversationAccessCache accessCache;

    @Mock
    private ChatAttachmentStateService attachmentStateService;

    private ChatIngestServiceImpl ingestService;
    private ChatRabbitProperties rabbitProperties;

    @BeforeEach
    void setUp() {
        rabbitProperties = new ChatRabbitProperties();
        rabbitProperties.setShards(4);
        rabbitProperties.setConfirmTimeoutMs(1000L);
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        ingestService = new ChatIngestServiceImpl(
                rabbitTemplate,
                rabbitProperties,
                accessCache,
                attachmentStateService,
                mapper
        );
    }

    @Test
    void routesMessagesToDeterministicConversationShardAndReturnsSent() {
        UUID senderId = UUID.randomUUID();
        UUID partnerId = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        UUID clientId1 = UUID.randomUUID();
        UUID clientId2 = UUID.randomUUID();

        UserPrincipal principal = UserPrincipal.builder()
                .id(senderId)
                .email("student@csv.vn")
                .fullName("Sinh Vien A")
                .status(UserStatus.ACTIVE)
                .authorities(Set.of())
                .build();

        when(accessCache.verifyAndGetPartner(senderId, conversationId)).thenReturn(partnerId);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).send(eq(ChatRabbitConfiguration.EXCHANGE), any(String.class), any(Message.class), any(CorrelationData.class));

        ChatIngestResponse response = ingestService.ingest(principal, List.of(
                new ChatMessageSendRequest(conversationId, "Chao ban", clientId1.toString(), null),
                new ChatMessageSendRequest(conversationId, "Sach con khong?", clientId2.toString(), null)
        ));

        assertThat(response.status()).isEqualTo("SENT");
        assertThat(response.acceptedClientMessageIds()).containsExactly(clientId1.toString(), clientId2.toString());

        ArgumentCaptor<String> routingCaptor = ArgumentCaptor.forClass(String.class);
        verify(rabbitTemplate, org.mockito.Mockito.times(2))
                .send(eq(ChatRabbitConfiguration.EXCHANGE), routingCaptor.capture(), any(Message.class), any(CorrelationData.class));

        String expectedQueue = ChatRabbitConfiguration.queueName(
                ChatRabbitConfiguration.resolveShard(4, conversationId)
        );
        assertThat(routingCaptor.getAllValues()).containsOnly(expectedQueue);
    }

    @Test
    void rejectsWhenBrokerNacksConfirm() {
        UUID senderId = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();

        UserPrincipal principal = UserPrincipal.builder()
                .id(senderId)
                .email("student@csv.vn")
                .fullName("Sinh Vien A")
                .status(UserStatus.ACTIVE)
                .authorities(Set.of())
                .build();

        when(accessCache.verifyAndGetPartner(senderId, conversationId)).thenReturn(UUID.randomUUID());
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "quorum unavailable"));
            return null;
        }).when(rabbitTemplate).send(eq(ChatRabbitConfiguration.EXCHANGE), any(String.class), any(Message.class), any(CorrelationData.class));

        assertThatThrownBy(() -> ingestService.ingest(principal, List.of(
                new ChatMessageSendRequest(conversationId, "Test", clientId.toString(), null)
        )))
                .isInstanceOf(ChatCommandException.class)
                .extracting("commandCode")
                .isEqualTo(ChatErrorCode.DURABLE_UNAVAILABLE);
    }
}
