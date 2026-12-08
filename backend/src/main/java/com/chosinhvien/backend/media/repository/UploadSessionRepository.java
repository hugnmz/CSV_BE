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

    List<UploadSession> findFirst100ByClosedFalseAndExpiresAtBeforeOrderByExpiresAt(Instant now);
}