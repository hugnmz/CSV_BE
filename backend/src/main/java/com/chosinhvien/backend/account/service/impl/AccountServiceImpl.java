package com.chosinhvien.backend.account.service.impl;

import com.chosinhvien.backend.account.dto.request.UpdateProfileRequest;
import com.chosinhvien.backend.account.dto.response.MyProfileResponse;
import com.chosinhvien.backend.account.dto.response.PublicProfileResponse;
import com.chosinhvien.backend.account.service.AccountService;
import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.mapper.UserMapper;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountServiceImpl implements AccountService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final MarketPostRepository marketPostRepository;

    @Override
    @Transactional(readOnly = true)
    public PublicProfileResponse getPublicProfile(UUID userId) {
        User user = userRepository.findByIdWithSchool(userId).orElseThrow(
                () -> new NotFoundException("User", "userId", userId)
        );

        // Fix #7 — Dùng tên method mới từ MarketPostRepository
        long totalListings = marketPostRepository.countActiveListingsBySellerId(user.getId());
        long soldListings = marketPostRepository.countSoldListingsBySellerId(user.getId());

        // Fix #1 — Null-safe cho user.getSchool()
        String schoolName = user.getSchool() != null ? user.getSchool().getName() : null;

        return PublicProfileResponse.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .avatarUrl(user.getAvatarUrl())
                .reputationScore(user.getReputationScore())
                .verifiedStudent(user.getVerifiedStudent())
                .schoolName(schoolName)
                .joinedAt(user.getCreatedAt())
                .totalListings(totalListings)
                .soldListings(soldListings)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public MyProfileResponse getMyProfile(UUID userId) {
        User user = userRepository.findByIdWithSchool(userId).orElseThrow(
                () -> new NotFoundException("User", "userId", userId)
        );

        // Fix #1 — Null-safe cho user.getSchool()
        String schoolName = user.getSchool() != null ? user.getSchool().getName() : null;

        return MyProfileResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .avatarUrl(user.getAvatarUrl())
                .reputationScore(user.getReputationScore())
                .verifiedStudent(user.getVerifiedStudent())
                .schoolName(schoolName)
                .joinedAt(user.getCreatedAt())
                // Fix #2 — verificationStatus phải là trạng thái xác thực thẻ SV,
                // không phải UserStatus (ACTIVE/BLOCKED). Tạm trả NONE cho đến khi
                // có StudentVerificationRepository.
                // TODO: query student_verification_requests WHERE user_id = userId ORDER BY createdAt DESC LIMIT 1
                .verificationStatus("NONE")
                .build();
    }

    @Override
    @Transactional
    public MyProfileResponse updateMyProfile(UpdateProfileRequest request, UserPrincipal userPrincipal) {
        User user = userRepository.findByIdWithSchool(userPrincipal.getId()).orElseThrow(
                () -> new NotFoundException("User", "userId", userPrincipal.getId())
        );

        user.setFullName(request.fullName());

        // Fix #6 — Explicit save để rõ ràng, dù JPA dirty-checking sẽ auto-flush
        userRepository.save(user);

        log.info("[AccountService] User {} updated profile: fullName='{}'",
                user.getId(), user.getFullName());

        // Fix #1 — Null-safe cho user.getSchool()
        String schoolName = user.getSchool() != null ? user.getSchool().getName() : null;

        return MyProfileResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .avatarUrl(user.getAvatarUrl())
                .reputationScore(user.getReputationScore())
                .verifiedStudent(user.getVerifiedStudent())
                .schoolName(schoolName)
                .joinedAt(user.getCreatedAt())
                // Fix #2 — verificationStatus phải là trạng thái xác thực thẻ SV
                // TODO: query student_verification_requests WHERE user_id = userId ORDER BY createdAt DESC LIMIT 1
                .verificationStatus("NONE")
                .build();
    }
}
