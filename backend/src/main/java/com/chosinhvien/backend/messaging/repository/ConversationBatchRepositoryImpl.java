package com.chosinhvien.backend.messaging.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ConversationBatchRepositoryImpl implements ConversationBatchRepository {

    private static final String UPDATE_CONVERSATION_SQL = """
            UPDATE conversations
            SET updated_at = CASE
                WHEN updated_at IS NULL OR updated_at < ? THEN ?
                ELSE updated_at
            END
            WHERE id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void batchAdvanceUpdatedAt(Map<UUID, Instant> conversationTimestamps) {
        if (conversationTimestamps == null || conversationTimestamps.isEmpty()) {
            return;
        }

        List<Map.Entry<UUID, Instant>> entries = new ArrayList<>(conversationTimestamps.entrySet());
        jdbcTemplate.batchUpdate(UPDATE_CONVERSATION_SQL, entries, entries.size(), (ps, item) -> {
            Timestamp ts = Timestamp.from(item.getValue());
            ps.setTimestamp(1, ts);
            ps.setTimestamp(2, ts);
            ps.setObject(3, item.getKey());
        });
    }
}
