package com.chosinhvien.backend.media.repository;

import com.chosinhvien.backend.media.entity.MediaObject;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MediaObjectRepository extends JpaRepository<MediaObject, UUID> {
    List<MediaObject> findByUploadIdOrderById(UUID upload);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from MediaObject o where o.id=:id")
    Optional<MediaObject> lock(@Param("id") UUID id);

    // Lấy các object đã yêu cầu xóa, chưa xóa xong và đã tới thời điểm deleteAfter
    @Query("select o.id from MediaObject o "
            + "where o.deleteRequested = true and o.deletedAt is null and o.deleteAfter <= :now "
            + "order by o.deleteAfter")
    List<UUID> due(@Param("now") Instant now, Pageable page);
}
