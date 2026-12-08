package com.chosinhvien.backend.media.repository;

import com.chosinhvien.backend.media.entity.MediaJob;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.*;

public interface MediaJobRepository extends JpaRepository<MediaJob, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from MediaJob j where j.id=:id")
    Optional<MediaJob> lock(@Param("id") UUID id);

    Optional<MediaJob> findByUploadId(UUID upload);

    @Query(
            "select j.id from MediaJob j where (j.status='WAITING' and j.nextAttemptAt<=:now and"
                    + " (j.dispatchedAt is null or j.dispatchedAt<:redispatch)) or (j.status='RUNNING'"
                    + " and j.leaseUntil<=:now) order by j.nextAttemptAt")
    List<UUID> due(
            @Param("now") Instant now, @Param("redispatch") Instant redispatch, Pageable page);
}