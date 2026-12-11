package com.chosinhvien.backend.auth.repository;

import com.chosinhvien.backend.auth.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    @Query("select u.id from User u where u.id in :ids and u.status = com.chosinhvien.backend.auth.common.UserStatus.ACTIVE")
    java.util.Set<UUID> activeAccountIds(@Param("ids") java.util.Collection<UUID> ids);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockForChatQuota(@Param("id") UUID id);

    Optional<User> findByEmail(String email);

    Boolean existsByEmail(String email);

    @Query("SELECT u FROM User u LEFT JOIN FETCH u.school WHERE u.id = :id")
    Optional<User> findByIdWithSchool(@Param("id") UUID id);

    @Query("""
        SELECT u FROM User u 
        WHERE u.school.id = :schoolId AND u.id != :userId
        ORDER BY u.createdAt DESC, u.id DESC
    """)
    List<User> findPeersInitial(
            @Param("schoolId") UUID schoolId,
            @Param("userId") UUID userId,
            Pageable pageable
    );

    @Query("""
        SELECT u FROM User u 
        WHERE u.school.id = :schoolId AND u.id != :userId
          AND (u.createdAt < :cursorCreatedAt OR (u.createdAt = :cursorCreatedAt AND u.id < :cursorId))
        ORDER BY u.createdAt DESC, u.id DESC
    """)
    List<User> findPeersAfterCursor(
            @Param("schoolId") UUID schoolId,
            @Param("userId") UUID userId,
            @Param("cursorCreatedAt") Instant cursorCreatedAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable
    );

    interface UserSearchRow {
        UUID getId();
        String getFullName();
        String getAvatarUrl();
        UUID getSchoolId();
        String getSchoolName();
        Boolean getVerifiedStudent();
        Double getReputationScore();
    }

    /**
     * Tìm kiếm người dùng ACTIVE theo tên không dấu (PostgreSQL immutable_unaccent + pg_trgm) và lọc trường tùy chọn.
     * Tuyệt đối không chọn cột email.
     */
    @Query(
        value = """
            SELECT u.id AS id,
                   u.full_name AS fullName,
                   u.avatar_url AS avatarUrl,
                   s.id AS schoolId,
                   s.name AS schoolName,
                   u.verified_student AS verifiedStudent,
                   u.reputation_score AS reputationScore
            FROM users u
            LEFT JOIN schools s ON s.id = u.school_id
            WHERE u.status = 'ACTIVE'
              AND (:excludeUserId IS NULL OR u.id <> CAST(:excludeUserId AS uuid))
              AND (:schoolId IS NULL OR u.school_id = CAST(:schoolId AS uuid))
              AND (
                  :escapedQuery IS NULL
                  OR immutable_unaccent(lower(u.full_name)) LIKE ('%' || immutable_unaccent(lower(:escapedQuery)) || '%') ESCAPE '\\'
              )
            ORDER BY
                CASE
                    WHEN :rawQuery IS NOT NULL THEN similarity(immutable_unaccent(lower(u.full_name)), immutable_unaccent(lower(:rawQuery)))
                    ELSE 0
                END DESC,
                u.reputation_score DESC,
                u.created_at DESC
        """,
        countQuery = """
            SELECT COUNT(u.id)
            FROM users u
            WHERE u.status = 'ACTIVE'
              AND (:excludeUserId IS NULL OR u.id <> CAST(:excludeUserId AS uuid))
              AND (:schoolId IS NULL OR u.school_id = CAST(:schoolId AS uuid))
              AND (
                  :escapedQuery IS NULL
                  OR immutable_unaccent(lower(u.full_name)) LIKE ('%' || immutable_unaccent(lower(:escapedQuery)) || '%') ESCAPE '\\'
              )
        """,
        nativeQuery = true
    )
    Page<UserSearchRow> searchActiveUsers(
            @Param("rawQuery") String rawQuery,
            @Param("escapedQuery") String escapedQuery,
            @Param("schoolId") UUID schoolId,
            @Param("excludeUserId") UUID excludeUserId,
            Pageable pageable
    );
}
