package com.chosinhvien.backend.auth.repository;

import com.chosinhvien.backend.auth.entity.AccessTokenRevocation;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.*;

public interface AccessTokenRevocationRepository extends Repository<AccessTokenRevocation, String> {
    @Query(value = """
            SELECT EXISTS(SELECT 1 FROM access_token_revocations WHERE fingerprint=cast(:fingerprint AS varchar) AND expires_at>now())
                OR EXISTS(SELECT 1 FROM access_session_revocations WHERE session_id=cast(:session AS uuid) AND expires_at>now())
            """, nativeQuery = true)
    boolean isRevoked(@Param("fingerprint") String fingerprint, @Param("session") UUID session);
    @Modifying @Query(value = """
            INSERT INTO access_token_revocations(fingerprint,expires_at) VALUES (:fingerprint,:expiry)
            ON CONFLICT(fingerprint) DO UPDATE SET expires_at=greatest(access_token_revocations.expires_at,excluded.expires_at)
            """, nativeQuery = true)
    void record(@Param("fingerprint") String fingerprint, @Param("expiry") Instant expiry);
    @Query("select r.fingerprint from AccessTokenRevocation r where r.fingerprint in :ids and r.expiresAt>:now")
    Set<String> findActive(@Param("ids") Collection<String> ids, @Param("now") Instant now);
    @Modifying @Query("delete from AccessTokenRevocation r where r.expiresAt<=CURRENT_TIMESTAMP")
    void prune();
}
