package com.chosinhvien.backend.account.dto.response;

import lombok.Builder;

import java.util.UUID;

/**
 * Thông tin công khai khi tìm kiếm người dùng (tuyệt đối không trả email).
 */
@Builder
public record UserSearchItemResponse(
        UUID id,
        String fullName,
        String avatarUrl,
        UUID schoolId,
        String schoolName,
        Boolean verifiedStudent,
        Double reputationScore
) {
}
