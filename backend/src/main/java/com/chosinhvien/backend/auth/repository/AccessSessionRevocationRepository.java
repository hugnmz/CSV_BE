package com.chosinhvien.backend.auth.repository;

import com.chosinhvien.backend.auth.entity.AccessSessionRevocation;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.*;

public interface AccessSessionRevocationRepository extends Repository<AccessSessionRevocation, UUID> {
    @Modifying @Query(value = """
            INSERT INTO access_session_revocations(session_id,expires_at) VALUES (:session,:expiry)
            ON CONFLICT(session_id) DO UPDATE SET expires_at=greatest(access_session_revocations.expires_at,excluded.expires_at)
            """, nativeQuery = true)
    void record(@Param("session") UUID session, @Param("expiry") Instant expiry);
    @Query("select r.sessionId from AccessSessionRevocation r where r.sessionId in :ids and r.expiresAt>:now")
    Set<UUID> findActive(@Param("ids") Collection<UUID> ids, @Param("now") Instant now);
    @Modifying @Query("delete from AccessSessionRevocation r where r.expiresAt<=CURRENT_TIMESTAMP")
    void prune();
}
