package com.chosinhvien.backend.auth.repository;

import com.chosinhvien.backend.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    Optional<RefreshToken> findAllByUser_Id(UUID userId);


    void deleteByUser_Id(UUID userId);

    // ktra xem token có tồn tại theo hash và chưa bị thu hồi
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    RefreshToken findByTokenHashAndRevokedFalse(String tokenHash);
}
