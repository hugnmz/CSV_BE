package com.chosinhvien.backend.messaging.worker;

import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import com.chosinhvien.backend.messaging.service.ChatBatchPersistenceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareBatchMessageListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ChatPersistBatchWorker implements ChannelAwareBatchMessageListener {

    private final ChatBatchPersistenceService batchPersistenceService;
    private final ObjectMapper objectMapper;


    // nhận vào 1 list message từ rabbit
    @Override
    public void onMessageBatch(List<Message> messages, Channel channel) {
        if (messages == null || messages.isEmpty()) {
            return;
        }

        List<ChatPersistEnvelope> validEnvelopes = new ArrayList<>(messages.size());
        List<Long> validTags = new ArrayList<>(messages.size());


        // xử lý batch message
        for (Message message : messages) {
            long tag = message.getMessageProperties().getDeliveryTag();
            try {
                ChatPersistEnvelope envelope = objectMapper.readValue(message.getBody(), ChatPersistEnvelope.class);
                validEnvelopes.add(envelope);
                validTags.add(tag);
            } catch (Exception malformed) {
                log.warn("Rejecting malformed chat persist frame tag={}", tag);
                rejectSingle(channel, tag, false);
            }
        }

        if (validEnvelopes.isEmpty()) {
            return;
        }

        try {
            batchPersistenceService.persistBatch(validEnvelopes);
            ackResolved(channel, messages.size(), validTags);
        } catch (RuntimeException ex) {
            log.warn("Chat batch persistence deferred size={} error={}", validEnvelopes.size(), ex.getClass().getSimpleName());
            nackAll(channel, validTags);
        }
    }

    private void ackResolved(Channel channel, int rawBatchSize, List<Long> validTags) {
        try {
            if (validTags.size() == rawBatchSize) {
                channel.basicAck(validTags.getLast(), true);
                return;
            }
            for (long tag : validTags) {
                channel.basicAck(tag, false);
            }
        } catch (IOException ex) {
            log.warn("Failed to ACK chat persist batch ({})", ex.getClass().getSimpleName());
        }
    }

    private void nackAll(Channel channel, List<Long> tags) {
        for (long tag : tags) {
            rejectSingle(channel, tag, true);
        }
    }

    private void rejectSingle(Channel channel, long tag, boolean requeue) {
        try {
            channel.basicNack(tag, false, requeue);
        } catch (IOException ex) {
            log.warn("Failed to NACK chat persist frame tag={}", tag);
        }
    }
}
