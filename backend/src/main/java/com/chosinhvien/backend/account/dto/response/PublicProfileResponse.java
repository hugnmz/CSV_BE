package com.chosinhvien.backend.account.dto.response;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

// Fix #10 — Xóa import java.time.LocalDateTime không sử dụng
@Builder
public record PublicProfileResponse(
        UUID id,
        String fullName,
        String avatarUrl,
        Double reputationScore,
        Boolean verifiedStudent,
        String schoolName,
        Instant joinedAt,
        long totalListings,       // đếm market_posts còn ACTIVE
        long soldListings     // đếm SOLD
) {
}
