package com.chosinhvien.backend.auth.service.impl;

import com.chosinhvien.backend.auth.common.UserStatus;
import com.chosinhvien.backend.auth.dto.request.GoogleCallbackRequest;
import com.chosinhvien.backend.auth.dto.request.GoogleUserInfo;
import com.chosinhvien.backend.auth.dto.request.TokenRefreshRequest;
import com.chosinhvien.backend.auth.dto.response.AuthResponse;
import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.auth.entity.RefreshToken;
import com.chosinhvien.backend.auth.entity.Role;
import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.mapper.UserMapper;
import com.chosinhvien.backend.auth.repository.RefreshTokenRepository;
import com.chosinhvien.backend.auth.repository.RoleRepository;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.auth.service.AuthService;
import com.chosinhvien.backend.auth.service.GoogleAuthService;
import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.exception.UnauthorizedException;
import com.chosinhvien.backend.common.security.AccessTokenRevocations;
import com.chosinhvien.backend.common.security.JwtTokenProvider;
import com.chosinhvien.backend.common.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final GoogleAuthService googleAuthService;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserMapper userMapper;
    private final AccessTokenRevocations revocations;

    @Value("${jwt.refresh-expiration-ms}")
    private long refreshExpirationMs;


    @Value("${jwt.expiration-ms}") // 15 phút
    private long jwtExpirationMs;

    @Override
    @Transactional
    public AuthResponse loginWithGoogle(GoogleCallbackRequest request) {

        GoogleUserInfo userInfo = googleAuthService.getGoogleUserInfo(request.getCode());

        if (userInfo == null || userInfo.getEmail() == null) {
            throw new BadRequestException("Không lấy được thông tin tài khoản Google");
        }
        if (Boolean.FALSE.equals(userInfo.getEmailVerified())) {
            throw new BadRequestException("Email Google chưa được xác minh");
        }

        String email = userInfo.getEmail().toLowerCase();
        Optional<User> user = userRepository.findByEmail(email);
        User currUser;
        if (user.isEmpty()) {
            Role newRole = roleRepository.findByCode("USER")
                    .orElseThrow(() -> new NotFoundException("Role", "code", "USER"));

            String fullName = (userInfo.getName() != null && !userInfo.getName().isBlank())
                    ? userInfo.getName() : email;

            User newUser = User.builder()
                    .email(email)
                    .fullName(fullName)
                    .avatarUrl(userInfo.getPicture())
                    .roles(new HashSet<>(Set.of(newRole)))
                    .build();

            currUser = userRepository.save(newUser);
        } else {
            currUser = user.get();

            if (currUser.getStatus() != UserStatus.ACTIVE) {
                throw new ForbiddenException("Tài khoản đã bị khóa hoặc vô hiệu hóa");
            }
        }

        return issueTokens(currUser, UUID.randomUUID());
    }

    /*
    Cấp access token mới + xoay vòng (rotate) refresh token.
     */
    @Override
    @Transactional
    public AuthResponse refreshtoken(TokenRefreshRequest request) {
        if (request == null || request.getRefreshToken() == null || request.getRefreshToken().isBlank()) {
            throw new UnauthorizedException("Thiếu Refresh Token");
        }
        String tokenHash = DigestUtils.sha256Hex(request.getRefreshToken());

        RefreshToken oldToken = refreshTokenRepository.findByTokenHashAndRevokedFalse(tokenHash);

        if (oldToken == null) {
            throw new UnauthorizedException("Refresh Token không hợp lệ hoặc đã bị thu hồi");
        }

        if (oldToken.getExpiresAt().isBefore(Instant.now())) {
            oldToken.setRevoked(true);
            refreshTokenRepository.save(oldToken);
            throw new UnauthorizedException("Refresh Token đã hết hạn. Vui lòng đăng nhập lại!");
        }

        User user = oldToken.getUser();
        if (user.getStatus() != UserStatus.ACTIVE) {
            oldToken.setRevoked(true);
            refreshTokenRepository.save(oldToken);
            throw new ForbiddenException("Tài khoản đã bị khóa hoặc vô hiệu hóa");
        }

        if (revocations.revoked(null, oldToken.getSessionId())) throw new UnauthorizedException("Phiên đã bị thu hồi");
        AuthResponse response = issueTokens(user, oldToken.getSessionId());
        oldToken.setRevoked(true);
        oldToken.setReplacedByToken(DigestUtils.sha256Hex(response.getRefreshToken()));
        refreshTokenRepository.save(oldToken);
        return response;
    }

    @Override
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return; // không có token => coi như đã đăng xuất
        }
        RefreshToken token = refreshTokenRepository.findByTokenHash(DigestUtils.sha256Hex(refreshToken)).orElse(null);
        if (token != null) {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
            revocations.revoke(null, token.getSessionId(), Instant.now().plusMillis(Math.max(jwtExpirationMs, refreshExpirationMs)));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUserProfile(UserPrincipal currentUser) {
        if (currentUser == null) {
            throw new UnauthorizedException("Chưa đăng nhập");
        }

        User user = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new NotFoundException("User", "id", currentUser.getId()));

        return userMapper.toUserProfile(user);
    }

    private AuthResponse issueTokens(User user, UUID sessionId) {
        UserPrincipal userPrincipal = UserPrincipal.create(user);
        String accessToken = jwtTokenProvider.generateAccessToken(userPrincipal, sessionId);

        String rawRefreshToken = UUID.randomUUID().toString();
        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .tokenHash(DigestUtils.sha256Hex(rawRefreshToken))
                .sessionId(sessionId)
                .expiresAt(Instant.now().plusMillis(refreshExpirationMs))
                .revoked(false)
                .build();
        refreshTokenRepository.save(refreshToken);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(rawRefreshToken)
                .expiresIn(jwtExpirationMs)
                .user(userMapper.toUserProfile(user))
                .build();
    }
}
