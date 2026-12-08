package com.chosinhvien.backend.media.repository;

import com.chosinhvien.backend.media.entity.MediaOutbox;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MediaOutboxRepository extends JpaRepository<MediaOutbox, UUID> {

    // Khóa bi quan một bản ghi outbox trước khi cập nhật trạng thái phát hoặc lịch thử lại
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from MediaOutbox o where o.id = :id")
    Optional<MediaOutbox> lock(@Param("id") UUID id);

    // Kiểm tra có bản ghi outbox nào chưa gửi được quá ngưỡng thời gian hay không (dấu hiệu broker gặp sự cố)
    @Query("select case when count(o) > 0 then true else false end "
            + "from MediaOutbox o where o.sentAt is null and o.createdAt < :threshold")
    boolean existsStalledBefore(@Param("threshold") Instant threshold);

    // Lấy danh sách ID outbox đến hạn phát sang RabbitMQ (chưa gửi và không bị lease bởi relay khác)
    @Query("select o.id from MediaOutbox o "
            + "where o.sentAt is null "
            + "and o.nextAttemptAt <= :now "
            + "and (o.leaseUntil is null or o.leaseUntil <= :now) "
            + "order by o.nextAttemptAt asc")
    List<UUID> findDueIds(@Param("now") Instant now, Pageable pageable);

    // Kiểm tra job đã có outbox chưa gửi hay chưa để watchdog không tạo trùng sự kiện
    boolean existsByJobIdAndSentAtIsNull(UUID jobId);
}
