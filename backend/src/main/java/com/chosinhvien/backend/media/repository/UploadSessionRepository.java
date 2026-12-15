package com.chosinhvien.backend.media.repository;


import com.chosinhvien.backend.media.entity.UploadSession;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.*;

public interface UploadSessionRepository extends JpaRepository<UploadSession, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from UploadSession s where s.id=:id")
    Optional<UploadSession> lock(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from UploadSession s where s.id in :ids order by s.id asc")
    List<UploadSession> lockAllByIdInOrderById(@Param("ids") Collection<UUID> ids);

    List<UploadSession> findFirst100ByClosedFalseAndExpiresAtBeforeOrderByExpiresAt(Instant now);

    @Query(value = """
        SELECT id
        FROM media_upload_sessions
        WHERE closed = false AND expires_at < :now
        ORDER BY expires_at ASC
        LIMIT 100
        """, nativeQuery = true)
    List<UUID> findFirst100IdsByClosedFalseAndExpiresAtBeforeOrderByExpiresAt(@Param("now") Instant now);
}