package com.chosinhvien.backend.account.dto.response;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

// Fix #10 — Xóa import java.time.LocalDateTime không sử dụng
@Builder
public record MyProfileResponse(UUID id,
                                String email,
                                String fullName,
                                String avatarUrl,
                                Double reputationScore,
                                Boolean verifiedStudent,
                                String schoolName,
                                Instant joinedAt,
                                String verificationStatus // NONE | PENDING | APPROVED | REJECTED
                                 ) {
}
