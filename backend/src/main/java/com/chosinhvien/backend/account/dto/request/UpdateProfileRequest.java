package com.chosinhvien.backend.account.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Fix #9 — Thêm @NotBlank cho fullName: tên không được để trống hoặc chỉ chứa khoảng trắng
public record UpdateProfileRequest(
        @NotBlank @Size(min = 2, max = 100) String fullName,
        @Size(max = 500) String avatarUrl  // nullable — cập nhật avatar sẽ làm sau
) {
}
