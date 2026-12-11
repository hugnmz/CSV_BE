package com.chosinhvien.backend.account.controller;

import com.chosinhvien.backend.account.dto.request.UpdateProfileRequest;
import com.chosinhvien.backend.account.dto.response.MyProfileResponse;
import com.chosinhvien.backend.account.dto.response.PublicProfileResponse;
import com.chosinhvien.backend.account.dto.response.UserSearchItemResponse;
import com.chosinhvien.backend.account.service.AccountService;
import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.PageResponse;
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
@Tag(name = "3. Account", description = "Quản lý hồ sơ & tìm kiếm người dùng")
public class AccountController {

    private final AccountService accountService;

    @Operation(
        summary = "Tìm kiếm người dùng",
        description = "Tìm kiếm sinh viên đang hoạt động theo tên (hỗ trợ tiếng Việt không dấu) và lọc theo trường. Yêu cầu đăng nhập, không trả email."
    )
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<PageResponse<UserSearchItemResponse>>> searchUsers(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(required = false) UUID schoolId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal UserPrincipal currUser
    ) {
        PageResponse<UserSearchItemResponse> response = accountService.searchUsers(
                query, schoolId, page, size, currUser
        );
        return ResponseBuilder.ok(response);
    }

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

    @Operation(
        summary = "Xem hồ sơ cá nhân của tôi",
        description = "Trả về thông tin đầy đủ hồ sơ người dùng đang đăng nhập, bao gồm email, trường và thống kê tin đăng."
    )
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<MyProfileResponse>> getMyProfile(
            @AuthenticationPrincipal UserPrincipal currUser
    ) {
        MyProfileResponse user = accountService.getMyProfile(currUser.getId());
        return ResponseBuilder.ok(user);
    }

    @Operation(
        summary = "Cập nhật hồ sơ cá nhân",
        description = "Cho phép người dùng đang đăng nhập cập nhật họ tên, trường học và ảnh đại diện (qua media pipeline)."
    )
    @PreAuthorize("isAuthenticated()")
    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<MyProfileResponse>> updateProfile(
            @Valid @RequestBody UpdateProfileRequest request,
            @AuthenticationPrincipal UserPrincipal currUser
    ) {
        log.info("[AccountController] User {} requested profile update", currUser.getId());
        MyProfileResponse myProfileResponse = accountService.updateMyProfile(request, currUser);
        return ResponseBuilder.ok(myProfileResponse);
    }
}
