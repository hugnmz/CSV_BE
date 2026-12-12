package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import com.chosinhvien.backend.messaging.service.model.SequencedPersistRow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class MessageBatchRepositoryImpl implements MessageBatchRepository {

    private static final String INSERT_SQL = """
            INSERT INTO messages (
                id, conversation_id, sender_id, content, sequence_number,
                client_message_id, attachment_id, kind, metadata, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            ON CONFLICT (conversation_id, sender_id, client_message_id) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void insertBatchIgnoreConflicts(List<SequencedPersistRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }

        jdbcTemplate.batchUpdate(INSERT_SQL, rows, rows.size(), (ps, row) -> {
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
    }
}
