package com.chosinhvien.backend.listing.controller;

import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.listing.dto.response.SchoolResponse;
import com.chosinhvien.backend.listing.service.SchoolService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/schools")
@Slf4j
@Tag(name = "6. School & Community", description = "APIs kết nối cộng đồng sinh viên")
public class SchoolController {

    private final SchoolService schoolService;

    @GetMapping
    @Operation(summary = "Lấy danh sách trường đại học", description = "Dùng cho bộ lọc tìm kiếm sinh viên và cập nhật trường trong hồ sơ.")
    public ResponseEntity<ApiResponse<List<SchoolResponse>>> getAllSchools() {
        return ResponseBuilder.ok(schoolService.getAllSchools());
    }

    @GetMapping("/my/peers")
    @Operation(summary = "Lấy danh sách bạn bè cùng trường (Cursor Infinite Scroll)",
            description = "Yêu cầu đăng nhập. Hỗ trợ cuộn trang vô tận theo cursor mốc thời gian.")
    public ResponseEntity<ApiResponse<CursorPageResponse<UserProfileResponse>>> getMyPeers(
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "3") int limit,
            @AuthenticationPrincipal UserPrincipal userPrincipal
    ) {
        log.info("REST request to get peers with cursor: {}, limit: {} by user: {}", cursor, limit, userPrincipal != null ? userPrincipal.getId() : "anonymous");
        CursorPageResponse<UserProfileResponse> response = schoolService.findUserWithSchoolIds(userPrincipal, cursor, limit);
        return ResponseBuilder.ok(response);
    }
}
