package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.*;

public interface ChatAttachmentRepository extends JpaRepository<ChatAttachment, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from ChatAttachment a where a.id = :id")
    Optional<ChatAttachment> lock(@Param("id") UUID id);

    @Query("select coalesce(sum(a.sizeBytes),0) from ChatAttachment a where a.ownerId = :owner and a.createdAt >= :since")
    long reservedBytes(@Param("owner") UUID owner, @Param("since") Instant since);
    long countByOwnerIdAndCreatedAtGreaterThanEqual(UUID owner, Instant since);
    boolean existsByObjectKeyOrCandidateKey(String objectKey, String candidateKey);

    @Query("select a.id from ChatAttachment a where a.state in :states and a.nextAttemptAt <= :now order by a.nextAttemptAt")
    List<UUID> due(@Param("states") Collection<ChatAttachmentState> states, @Param("now") Instant now, Pageable page);

    @Query("""
            select a.id from ChatAttachment a where
              (a.state = 'QUARANTINED' and a.nextAttemptAt <= :now)
              or (a.state in ('UPLOADING','SCANNING') and a.leaseUntil <= :now)
              or (a.state in ('CANCELLED','REJECTED') and (a.objectKey is not null or a.candidateKey is not null))
              or (a.state = 'AVAILABLE' and a.candidateKey is not null)
              or (a.expiresAt <= :now and a.state not in ('CANCELLED','REJECTED')
                  and not exists (select m.id from Message m where m.attachmentId = a.id))
            order by a.nextAttemptAt
            """)
    List<UUID> work(@Param("now") Instant now, Pageable page);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE ChatAttachment a
        SET a.state = :state
        WHERE a.id IN :ids
        """)
    int updateStateByIds(
            @Param("ids") List<UUID> ids,
            @Param("state") ChatAttachmentState state
    );
}
