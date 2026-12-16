package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.media.service.MediaChatBindingService;
import com.chosinhvien.backend.messaging.common.ChatMessageValidator;
import com.chosinhvien.backend.messaging.dto.response.ChatSyncNudgeEvent;
import com.chosinhvien.backend.messaging.entity.ChatCounter;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import com.chosinhvien.backend.messaging.repository.ChatCounterRepository;
import com.chosinhvien.backend.messaging.repository.ConversationRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ChatBatchPersistenceService;
import com.chosinhvien.backend.messaging.service.ChatSyncNotifier;
import com.chosinhvien.backend.messaging.service.model.BatchDedupKey;
import com.chosinhvien.backend.messaging.service.model.SequencedPersistRow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChatBatchPersistenceServiceImpl implements ChatBatchPersistenceService {

    private final ConversationRepository conversationRepository;
    private final ChatCounterRepository counterRepository;
    private final MessageRepository messageRepository;
    private final MediaChatBindingService mediaChatBindingService;
    private final ChatSyncNotifier chatSyncNotifier;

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

            // loại các tín nhắn trùng
            deduplicated.putIfAbsent(
                    new BatchDedupKey(item.conversationId(), item.senderId(), item.clientMessageId()),
                    item
            );
        }

        if (deduplicated.isEmpty()) {
            return 0;
        }

        // gom toàn bộ tin nhắn hợp lệ vòa treemap (sắp xếp theo UUID đẻ nếu 2 worker cùng xử lí 1 map thì 2 worker sẽ lock lần lượt)
        Map<UUID, List<ChatPersistEnvelope>> grouped = new TreeMap<>();
        for (ChatPersistEnvelope item : deduplicated.values()) {
            grouped.computeIfAbsent(item.conversationId(), ignored -> new ArrayList<>()).add(item);
        }

        List<SequencedPersistRow> rowsToInsert = new ArrayList<>(deduplicated.size());
        Map<UUID, Instant> conversationTimestamps = new LinkedHashMap<>();
        Map<UUID, List<UUID>> conversationParticipants = new LinkedHashMap<>();
        Map<UUID, Long> conversationLatestSequences = new LinkedHashMap<>();

        for (Map.Entry<UUID, List<ChatPersistEnvelope>> entry : grouped.entrySet()) {
            UUID conversationId = entry.getKey();
            Optional<Conversation> conversationOpt = conversationRepository.findByIdForUpdate(conversationId);
            if (conversationOpt.isEmpty()) {
                continue;
            }
            Conversation conversation = conversationOpt.get();

            List<ChatPersistEnvelope> items = entry.getValue();

            // chống trùng. chỉ dữ lại tin nhắn chưa có clientMessagedId
            Set<UUID> existingClientIds = findExistingClientIds(conversationId, items);
            List<ChatPersistEnvelope> fresh = items.stream()
                    .filter(item -> !existingClientIds.contains(item.clientMessageId()))
                    .toList();

            if (fresh.isEmpty()) {
                continue;
            }

            // tọa mwois chatcounter hoặc lấy cái lassequence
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

            // tăng dần số index  cho từng tin nhắn mới
            for (int index = 0; index < fresh.size(); index++) {
                ChatPersistEnvelope envelope = fresh.get(index);
                long sequence = baseSequence + index + 1;
                rowsToInsert.add(new SequencedPersistRow(envelope, sequence));
                Instant createdAt = envelope.createdAt() != null ? envelope.createdAt() : Instant.now();
                if (createdAt.isAfter(latestAt)) {
                    latestAt = createdAt;
                }
            }


            // update latest sequence
            long latestSequence = baseSequence + fresh.size();
            counter.setLastSequence(latestSequence);
            counterRepository.save(counter);
            conversationTimestamps.put(conversationId, latestAt);
            conversationLatestSequences.put(conversationId, latestSequence);

            List<UUID> participants = new ArrayList<>(2);
            if (conversation.getBuyer() != null && conversation.getBuyer().getId() != null) {
                participants.add(conversation.getBuyer().getId());
            }
            if (conversation.getSeller() != null && conversation.getSeller().getId() != null) {
                participants.add(conversation.getSeller().getId());
            }
            if (!participants.isEmpty()) {
                conversationParticipants.put(conversationId, participants);
            }
        }

        if (rowsToInsert.isEmpty()) {
            return 0;
        }

        messageRepository.insertBatchIgnoreConflicts(rowsToInsert);
        conversationRepository.batchAdvanceUpdatedAt(conversationTimestamps);

        for (SequencedPersistRow row : rowsToInsert) {
            ChatPersistEnvelope env = row.envelope();
            if (env.attachmentId() != null && env.id() != null) {
                UUID uploadId = mediaChatBindingService.prepare(env.senderId(), env.conversationId(), env.attachmentId());
                if (uploadId != null) {
                    mediaChatBindingService.attach(uploadId, env.id());
                }
            }
        }

        // sau khi commit thì bắn noti cho cả 2
        for (Map.Entry<UUID, Long> entry : conversationLatestSequences.entrySet()) {
            UUID conversationId = entry.getKey();
            List<UUID> recipients = conversationParticipants.get(conversationId);
            if (recipients != null && !recipients.isEmpty()) {
                chatSyncNotifier.notifyAfterCommit(recipients, new ChatSyncNudgeEvent(conversationId, entry.getValue()));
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
