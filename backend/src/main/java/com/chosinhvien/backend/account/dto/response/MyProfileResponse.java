package com.chosinhvien.backend.account.dto.response;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record MyProfileResponse(
        UUID id,
        String email,
        String fullName,
        String avatarUrl,
        Double reputationScore,
        Boolean verifiedStudent,
        UUID schoolId,
        String schoolName,
        Instant joinedAt,
        String verificationStatus, // NONE | PENDING | APPROVED | REJECTED
        long totalListings,
        long soldListings,
        long hiddenListings
) {
}
