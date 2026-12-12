package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.media.service.MediaChatBindingService;
import com.chosinhvien.backend.messaging.common.ChatMessageValidator;
import com.chosinhvien.backend.messaging.entity.ChatCounter;
import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import com.chosinhvien.backend.messaging.repository.ChatCounterRepository;
import com.chosinhvien.backend.messaging.repository.ConversationRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ChatBatchPersistenceService;
import com.chosinhvien.backend.messaging.service.model.BatchDedupKey;
import com.chosinhvien.backend.messaging.service.model.SequencedPersistRow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChatBatchPersistenceServiceImpl implements ChatBatchPersistenceService {

    private final ConversationRepository conversationRepository;
    private final ChatCounterRepository counterRepository;
    private final MessageRepository messageRepository;
    private final ObjectProvider<MediaChatBindingService> mediaChatBindingProvider;

    @Override
    @Transactional(timeout = 15)
    public int persistBatch(List<ChatPersistEnvelope> batch) {
        if (batch == null || batch.isEmpty()) {
            return 0;
        }

        Map<BatchDedupKey, ChatPersistEnvelope> deduplicated = new LinkedHashMap<>();
        for (ChatPersistEnvelope item : batch) {
            if (item == null
                    || item.conversationId() == null
                    || item.senderId() == null
                    || item.clientMessageId() == null
                    || item.content() == null
                    || item.content().isBlank()) {
                continue;
            }
            deduplicated.putIfAbsent(
                    new BatchDedupKey(item.conversationId(), item.senderId(), item.clientMessageId()),
                    item
            );
        }

        if (deduplicated.isEmpty()) {
            return 0;
        }

        Map<UUID, List<ChatPersistEnvelope>> grouped = new TreeMap<>();
        for (ChatPersistEnvelope item : deduplicated.values()) {
            grouped.computeIfAbsent(item.conversationId(), ignored -> new ArrayList<>()).add(item);
        }

        List<SequencedPersistRow> rowsToInsert = new ArrayList<>(deduplicated.size());
        Map<UUID, Instant> conversationTimestamps = new LinkedHashMap<>();

        for (Map.Entry<UUID, List<ChatPersistEnvelope>> entry : grouped.entrySet()) {
            UUID conversationId = entry.getKey();
            if (conversationRepository.findByIdForUpdate(conversationId).isEmpty()) {
                continue;
            }

            List<ChatPersistEnvelope> items = entry.getValue();
            Set<UUID> existingClientIds = findExistingClientIds(conversationId, items);
            List<ChatPersistEnvelope> fresh = items.stream()
                    .filter(item -> !existingClientIds.contains(item.clientMessageId()))
                    .toList();

            if (fresh.isEmpty()) {
                continue;
            }

            ChatCounter counter = counterRepository.findById(conversationId)
                    .orElseGet(() -> ChatCounter.builder()
                            .conversationId(conversationId)
                            .lastSequence(messageRepository.findMaxSequence(conversationId))
                            .build());

            long baseSequence = counter.getLastSequence();
            if (baseSequence + fresh.size() > ChatMessageValidator.MAX_SAFE_SEQUENCE) {
                continue;
            }

            Instant latestAt = Instant.EPOCH;
            for (int index = 0; index < fresh.size(); index++) {
                ChatPersistEnvelope envelope = fresh.get(index);
                long sequence = baseSequence + index + 1;
                rowsToInsert.add(new SequencedPersistRow(envelope, sequence));
                Instant createdAt = envelope.createdAt() != null ? envelope.createdAt() : Instant.now();
                if (createdAt.isAfter(latestAt)) {
                    latestAt = createdAt;
                }
            }

            counter.setLastSequence(baseSequence + fresh.size());
            counterRepository.save(counter);
            conversationTimestamps.put(conversationId, latestAt);
        }

        if (rowsToInsert.isEmpty()) {
            return 0;
        }

        messageRepository.insertBatchIgnoreConflicts(rowsToInsert);
        conversationRepository.batchAdvanceUpdatedAt(conversationTimestamps);

        MediaChatBindingService mediaBinding = mediaChatBindingProvider != null
                ? mediaChatBindingProvider.getIfAvailable()
                : null;
        if (mediaBinding != null) {
            for (SequencedPersistRow row : rowsToInsert) {
                ChatPersistEnvelope env = row.envelope();
                if (env.attachmentId() != null && env.id() != null) {
                    UUID uploadId = mediaBinding.prepare(env.senderId(), env.conversationId(), env.attachmentId());
                    if (uploadId != null) {
                        mediaBinding.attach(uploadId, env.id());
                    }
                }
            }
        }

        return rowsToInsert.size();
    }

    private Set<UUID> findExistingClientIds(UUID conversationId, List<ChatPersistEnvelope> items) {
        List<UUID> clientIds = items.stream()
                .map(ChatPersistEnvelope::clientMessageId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (clientIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(messageRepository.findExistingClientMessageIds(conversationId, clientIds));
    }
}
