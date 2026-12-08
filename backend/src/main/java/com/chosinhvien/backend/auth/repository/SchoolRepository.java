package com.chosinhvien.backend.auth.repository;

import com.chosinhvien.backend.auth.entity.School;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SchoolRepository extends JpaRepository<School, UUID> {
    Optional<School> findById(UUID id);

    @Query(value = """
            select u.school_id from users u where u.id = :userId
            """, nativeQuery = true)
    UUID findSchoolIdByUserId(@Param("userId") UUID userId);
}
