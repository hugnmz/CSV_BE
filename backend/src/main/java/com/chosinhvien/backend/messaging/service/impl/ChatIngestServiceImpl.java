package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.common.ChatMessageValidator;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatIngestResponse;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import com.chosinhvien.backend.messaging.rabbit.ChatRabbitConfiguration;
import com.chosinhvien.backend.messaging.rabbit.ChatRabbitProperties;
import com.chosinhvien.backend.messaging.service.ChatIngestService;
import com.chosinhvien.backend.messaging.service.ConversationAccessCache;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class ChatIngestServiceImpl implements ChatIngestService {

    private static final String DEFAULT_METADATA = "{\"version\":1}";

    private final RabbitTemplate rabbitTemplate;
    private final ChatRabbitProperties rabbitProperties;
    private final ConversationAccessCache accessCache;
    private final ChatAttachmentStateService attachmentStateService;
    private final ObjectMapper objectMapper;

    public ChatIngestServiceImpl(
            @Qualifier("chatRabbitTemplate") RabbitTemplate rabbitTemplate,
            ChatRabbitProperties rabbitProperties,
            ConversationAccessCache accessCache,
            ChatAttachmentStateService attachmentStateService,
            ObjectMapper objectMapper
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitProperties = rabbitProperties;
        this.accessCache = accessCache;
        this.attachmentStateService = attachmentStateService;
        this.objectMapper = objectMapper;
    }

    @Override
    public ChatIngestResponse ingest(UserPrincipal principal, List<ChatMessageSendRequest> requests) {
        if (principal == null || requests == null || requests.isEmpty() || requests.size() > 20) {
            throw new ChatCommandException(ChatErrorCode.INVALID_CONTENT);
        }

        UUID senderId = principal.getId();
        Instant acceptedAt = Instant.now();
        List<ChatPersistEnvelope> envelopes = new ArrayList<>(requests.size());
        List<String> acceptedIds = new ArrayList<>(requests.size());

        for (ChatMessageSendRequest request : requests) {
            if (request == null || request.conversationId() == null) {
                throw new ChatCommandException(ChatErrorCode.INVALID_CONTENT);
            }
            String content = ChatMessageValidator.normalize(request.content());

            // tạo messageid
            UUID clientMessageId = ChatMessageValidator.clientId(request.clientMessageId());

            // kiểm tra cuộc hội thoại còn hiệu lực hay ko
            accessCache.verifyAndGetPartner(senderId, request.conversationId());

            if (request.attachmentId() != null) {
                ChatAttachment attachment = attachmentStateService.view(senderId, request.attachmentId());
                if (!attachment.getOwnerId().equals(senderId)
                        || !attachment.getConversationId().equals(request.conversationId())
                        || attachment.getState() != ChatAttachmentState.AVAILABLE
                        || !attachment.getFilename().equals(content)) {
                    throw new ChatCommandException(ChatErrorCode.INVALID_CONTENT, request.clientMessageId());
                }
            }

            envelopes.add(new ChatPersistEnvelope(
                    UUID.randomUUID(),
                    request.conversationId(),
                    senderId,
                    principal.getFullName(),
                    content,
                    clientMessageId,
                    request.attachmentId(),
                    request.attachmentId() == null ? "TEXT" : "FILE",
                    DEFAULT_METADATA,
                    acceptedAt
            ));
            acceptedIds.add(clientMessageId.toString());
        }

        publishAndConfirm(envelopes);
        return new ChatIngestResponse(acceptedIds, "SENT", acceptedAt);
    }

    @Override
    public void enqueueInternal(ChatPersistEnvelope envelope) {
        if (envelope == null || envelope.conversationId() == null || envelope.clientMessageId() == null) {
            return;
        }
        publishAndConfirm(List.of(envelope));
    }


    // public các message vao que
    private void publishAndConfirm(List<ChatPersistEnvelope> envelopes) {
        List<CorrelationData> correlations = new ArrayList<>(envelopes.size());

        try {
            for (ChatPersistEnvelope envelope : envelopes) {
                byte[] payload = serialize(envelope);
                Message message = MessageBuilder.withBody(payload)
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                        .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                        .setMessageId(envelope.id().toString())
                        .build();

                int shard = ChatRabbitConfiguration.resolveShard(
                        rabbitProperties.getShards(),
                        envelope.conversationId()
                );
                String routingKey = ChatRabbitConfiguration.queueName(shard);
                CorrelationData correlation = new CorrelationData(envelope.clientMessageId().toString());
                correlations.add(correlation);

                // gửi vào queue
                rabbitTemplate.send(ChatRabbitConfiguration.EXCHANGE, routingKey, message, correlation);
            }

            long timeoutMs = Math.max(500L, rabbitProperties.getConfirmTimeoutMs());
            for (CorrelationData correlation : correlations) {
                CorrelationData.Confirm confirm = correlation.getFuture().get(timeoutMs, TimeUnit.MILLISECONDS);
                if (confirm != null && !confirm.isAck()) {
                    throw new ChatCommandException(ChatErrorCode.DURABLE_UNAVAILABLE);
                }
                if (correlation.getReturned() != null) {
                    throw new ChatCommandException(ChatErrorCode.DURABLE_UNAVAILABLE);
                }
            }
        } catch (ChatCommandException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ChatCommandException(ChatErrorCode.DURABLE_UNAVAILABLE);
        } catch (Exception ex) {
            throw new ChatCommandException(ChatErrorCode.DURABLE_UNAVAILABLE);
        }
    }

    private byte[] serialize(ChatPersistEnvelope envelope) {
        try {
            return objectMapper.writeValueAsBytes(envelope);
        } catch (JsonProcessingException ex) {
            throw new ChatCommandException(ChatErrorCode.INVALID_CONTENT);
        }
    }
}
