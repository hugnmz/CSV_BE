package com.chosinhvien.backend.account.controller;


import com.chosinhvien.backend.account.dto.request.UpdateProfileRequest;
import com.chosinhvien.backend.account.dto.response.MyProfileResponse;
import com.chosinhvien.backend.account.dto.response.PublicProfileResponse;
import com.chosinhvien.backend.account.service.AccountService;
import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
@Slf4j
// Fix #8 — Đổi tag name chuẩn theo convention dự án
@Tag(name = "3. Account", description = "Quản lý hồ sơ người dùng")
public class AccountController {

    private final AccountService accountService;

    // Fix #5 — GET /{userId} là public (xem hồ sơ người bán)
    // SecurityConfig đã permit GET /api/v1/users/* nên không cần @PreAuthorize ở đây
    @Operation(
        summary = "Xem hồ sơ công khai của người dùng",
        description = "Trả về thông tin hồ sơ công khai của người bán: tên, avatar, trường, điểm uy tín, số tin đăng. Không yêu cầu đăng nhập."
    )
    @GetMapping("/{userId}")
    public ResponseEntity<ApiResponse<PublicProfileResponse>> getProfilePublic(
            @PathVariable UUID userId
            ) {
        PublicProfileResponse publicProfileResponse = accountService.getPublicProfile(userId);

        return ResponseBuilder.ok(publicProfileResponse);
    }

    // Fix #5 — /me endpoint yêu cầu authenticated, bảo vệ bằng @PreAuthorize
    @Operation(
        summary = "Xem hồ sơ cá nhân của tôi",
        description = "Trả về thông tin đầy đủ hồ sơ người dùng đang đăng nhập, bao gồm email và trạng thái xác thực sinh viên."
    )
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<MyProfileResponse>> getMyProfile(
            @AuthenticationPrincipal UserPrincipal currUser
    ){
        MyProfileResponse user = accountService.getMyProfile(currUser.getId());

        return ResponseBuilder.ok(user);
    }

    @Operation(
        summary = "Cập nhật hồ sơ cá nhân",
        description = "Cho phép người dùng đang đăng nhập cập nhật thông tin hồ sơ (họ tên, avatar). Yêu cầu đăng nhập."
    )
    // Fix #5 — /me endpoint yêu cầu authenticated, bảo vệ bằng @PreAuthorize
    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<MyProfileResponse>> updateProfile(
            @Valid @RequestBody UpdateProfileRequest request,
            @AuthenticationPrincipal UserPrincipal currUser
            ){
        log.info("[AccountController] User {} requested profile update", currUser.getId());
        MyProfileResponse myProfileResponse = accountService.updateMyProfile(request, currUser);

        return ResponseBuilder.ok(myProfileResponse);
    }
}
