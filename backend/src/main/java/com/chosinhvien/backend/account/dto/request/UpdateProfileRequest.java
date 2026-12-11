package com.chosinhvien.backend.account.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateProfileRequest(
        @NotBlank(message = "Tên hiển thị không được để trống")
        @Size(min = 2, max = 100, message = "Tên hiển thị phải từ 2 đến 100 ký tự")
        String fullName,
        UUID schoolId,
        UUID avatarMediaAssetId,
        @Size(max = 500) String avatarUrl // deprecated — giữ để backward-compatible JSON, backend bỏ qua
) {
}
