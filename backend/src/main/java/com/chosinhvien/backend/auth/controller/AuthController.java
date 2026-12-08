package com.chosinhvien.backend.auth.controller;

import com.chosinhvien.backend.auth.dto.response.AuthResponse;
import com.chosinhvien.backend.auth.dto.request.GoogleCallbackRequest;
import com.chosinhvien.backend.auth.dto.request.TokenRefreshRequest;
import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.auth.mapper.UserMapper;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.auth.service.AuthService;
import com.chosinhvien.backend.auth.service.GoogleAuthService;
import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth")
@Slf4j
@Tag(name = "1. Authentication & Authorization", description = "APIs xử lý Xác thực, Đăng nhập Google, Làm mới Token và Đăng xuất")
public class AuthController {

    private final AuthService authService;
    private final GoogleAuthService googleAuthService;
    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final com.chosinhvien.backend.common.security.JwtTokenProvider tokenProvider;

    private static final String REFRESH_COOKIE = "refresh_token";

    @Value("${jwt.refresh-expiration-ms}")
    private long refreshExpirationMs;

    @Value("${app.cookie-secure:false}")
    private boolean cookieSecure;


    @GetMapping("/google/url")
    @Operation(summary = "Lấy URL đăng nhập Google OAuth2", description = "Trả về URL cấp quyền của Google để Client (React/Mobile) mở trang đăng nhập.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy URL thành công")
    })
    public ResponseEntity<ApiResponse<String>> getGoogleAuthorizationUrl(){
        log.info("REST request to get Google Authorization URL");

        String url = googleAuthService.getGoogleAuthorizationUrl();
        return ResponseBuilder.ok(url);
    }

    @PostMapping("/google/callback")
    @Operation(summary = "Xác thực đăng nhập/đăng ký qua Google Authorization Code",
            description = "Client nhận authorization code từ Google rồi gửi về API này để nhận JWT Access Token và Refresh Token.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Đăng nhập/Đăng ký thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Mã Authorization Code không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Tài khoản bị khóa hoặc vô hiệu hóa")
    })
    public ResponseEntity<ApiResponse<AuthResponse>> googleCallback(
            @Valid @RequestBody GoogleCallbackRequest request,
            HttpServletResponse response
            ){

        log.info("REST request to authenticate Google Callback Code");
        AuthResponse authResponse = authService.loginWithGoogle(request);
        addRefreshCookie(response, authResponse.getRefreshToken(), refreshExpirationMs / 1000);

        return ResponseBuilder.ok(authResponse);
    }

    @PostMapping("/refresh-token")
    @Operation(summary = "Làm mới Access Token (JWT)",
            description = "Đọc Refresh Token từ HttpOnly cookie (hoặc body) và cấp Access Token mới, đồng thời xoay vòng Refresh Token.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Làm mới token thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Refresh Token không hợp lệ hoặc đã bị thu hồi/hết hạn")
    })
    public ResponseEntity<ApiResponse<AuthResponse>> refreshToken(
            @RequestBody(required = false) TokenRefreshRequest request,
            @CookieValue(name = REFRESH_COOKIE, required = false) String cookieToken,
            HttpServletResponse response){
        log.info("REST request to refresh Access Token");
        String token = resolveRefreshToken(request, cookieToken);
        AuthResponse authResponse = authService.refreshtoken(TokenRefreshRequest.builder().refreshToken(token).build());
        addRefreshCookie(response, authResponse.getRefreshToken(), refreshExpirationMs / 1000);
        return ResponseBuilder.ok(authResponse);
    }

    @PostMapping("/logout")
    @Operation(summary = "Đăng xuất tài khoản", description = "Thu hồi Refresh Token hiện tại (cookie hoặc body) và xóa cookie.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Đăng xuất thành công")
    })
    public ResponseEntity<ApiResponse<String>> logout(
            @RequestBody(required = false) TokenRefreshRequest request,
            @CookieValue(name = REFRESH_COOKIE, required = false) String cookieToken,
            @RequestHeader(name = "Authorization", required = false) String authorization,
            HttpServletResponse response) {
        log.info("REST request to logout user");
        authService.logout(resolveRefreshToken(request, cookieToken));
        tokenProvider.revokeAccessToken(authorization);
        addRefreshCookie(response, "", 0);
        return ResponseBuilder.ok("Đăng xuất thành công");
    }

    @GetMapping("/me")
    @Operation(summary = "Lấy thông tin tài khoản đang đăng nhập",
            description = "Yêu cầu đính kèm Header 'Authorization: Bearer <Access_Token>'. Trả về hồ sơ cá nhân hiện tại.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy hồ sơ thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc Token hết hạn")
    })
    public ResponseEntity<ApiResponse<UserProfileResponse>> getCurrentUser(
            @AuthenticationPrincipal UserPrincipal currentUser
    ){
        log.info("REST request to get current logged-in user profile: {}", currentUser != null ? currentUser.getUsername() : "anonymous");

        UserProfileResponse userProfileResponse = authService.getCurrentUserProfile(currentUser);
        return ResponseBuilder.ok(userProfileResponse);
    }

    private String resolveRefreshToken(TokenRefreshRequest request, String cookieToken) {
        if (cookieToken != null && !cookieToken.isBlank()) {
            return cookieToken;
        }
        return request != null ? request.getRefreshToken() : null;
    }

    private void addRefreshCookie(HttpServletResponse response, String value, long maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, value == null ? "" : value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(maxAgeSeconds)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}

