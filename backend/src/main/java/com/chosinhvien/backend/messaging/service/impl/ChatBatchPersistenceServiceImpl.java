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
import java.sql.Timestamp;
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
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChatBatchPersistenceServiceImpl implements ChatBatchPersistenceService {

    private static final String INSERT_SQL = """
            INSERT INTO messages (
                id, conversation_id, sender_id, content, sequence_number,
                client_message_id, attachment_id, kind, metadata, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            ON CONFLICT (conversation_id, sender_id, client_message_id) DO NOTHING
            """;

    private static final String UPDATE_CONVERSATION_SQL = """
            UPDATE conversations
            SET updated_at = CASE
                WHEN updated_at IS NULL OR updated_at < ? THEN ?
                ELSE updated_at
            END
            WHERE id = ?
            """;

    private final ConversationRepository conversationRepository;
    private final ChatCounterRepository counterRepository;
    private final MessageRepository messageRepository;
    private final JdbcTemplate jdbcTemplate;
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

        jdbcTemplate.batchUpdate(INSERT_SQL, rowsToInsert, rowsToInsert.size(), (ps, row) -> {
            ChatPersistEnvelope env = row.envelope();
            UUID messageId = env.id() != null ? env.id() : UUID.randomUUID();
            Instant createdAt = env.createdAt() != null ? env.createdAt() : Instant.now();
            String kind = env.kind() != null ? env.kind() : "TEXT";
            String metadata = env.metadata() != null ? env.metadata() : "{\"version\":1}";

            ps.setObject(1, messageId);
            ps.setObject(2, env.conversationId());
            ps.setObject(3, env.senderId());
            ps.setString(4, env.content());
            ps.setLong(5, row.sequenceNumber());
            ps.setObject(6, env.clientMessageId());
            ps.setObject(7, env.attachmentId());
            ps.setString(8, kind);
            ps.setString(9, metadata);
            ps.setTimestamp(10, Timestamp.from(createdAt));
        });

        List<Map.Entry<UUID, Instant>> timestampUpdates = new ArrayList<>(conversationTimestamps.entrySet());
        jdbcTemplate.batchUpdate(UPDATE_CONVERSATION_SQL, timestampUpdates, timestampUpdates.size(), (ps, item) -> {
            Timestamp ts = Timestamp.from(item.getValue());
            ps.setTimestamp(1, ts);
            ps.setTimestamp(2, ts);
            ps.setObject(3, item.getKey());
        });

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
        String placeholders = clientIds.stream().map(ignored -> "?").collect(Collectors.joining(","));
        Object[] args = new Object[clientIds.size() + 1];
        args[0] = conversationId;
        for (int index = 0; index < clientIds.size(); index++) {
            args[index + 1] = clientIds.get(index);
        }
        List<UUID> found = jdbcTemplate.query(
                "SELECT client_message_id FROM messages WHERE conversation_id = ? AND client_message_id IN (" + placeholders + ")",
                (rs, rowNum) -> rs.getObject(1, UUID.class),
                args
        );
        return new HashSet<>(found);
    }
}
