package com.chosinhvien.backend.account.service.impl;

import com.chosinhvien.backend.account.dto.request.UpdateProfileRequest;
import com.chosinhvien.backend.account.dto.response.MyProfileResponse;
import com.chosinhvien.backend.account.dto.response.PublicProfileResponse;
import com.chosinhvien.backend.account.dto.response.UserSearchItemResponse;
import com.chosinhvien.backend.account.service.AccountService;
import com.chosinhvien.backend.auth.entity.School;
import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.repository.SchoolRepository;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.utils.HtmlSanitizerUtil;
import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.media.service.MediaAvatarBindingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountServiceImpl implements AccountService {

    private static final int MAX_SEARCH_PAGE_SIZE = 20;

    private final UserRepository userRepository;
    private final SchoolRepository schoolRepository;
    private final MarketPostRepository marketPostRepository;
    private final ObjectProvider<MediaAvatarBindingService> mediaAvatarBindingServiceProvider;

    @Override
    @Transactional(readOnly = true)
    public PublicProfileResponse getPublicProfile(UUID userId) {
        User user = userRepository.findByIdWithSchool(userId).orElseThrow(
                () -> new NotFoundException("User", "userId", userId)
        );

        long totalListings = marketPostRepository.countActiveListingsBySellerId(user.getId());
        long soldListings = marketPostRepository.countSoldListingsBySellerId(user.getId());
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
        return toMyProfileResponse(user);
    }

    @Override
    @Transactional
    public MyProfileResponse updateMyProfile(UpdateProfileRequest request, UserPrincipal userPrincipal) {
        User user = userRepository.findByIdWithSchool(userPrincipal.getId()).orElseThrow(
                () -> new NotFoundException("User", "userId", userPrincipal.getId())
        );

        String sanitizedName = HtmlSanitizerUtil.sanitize(request.fullName().trim());
        if (sanitizedName.length() < 2) {
            throw new BadRequestException("Tên hiển thị phải có ít nhất 2 ký tự hợp lệ");
        }
        user.setFullName(sanitizedName);

        if (request.schoolId() != null) {
            School school = schoolRepository.findById(request.schoolId())
                    .orElseThrow(() -> new NotFoundException("School", "schoolId", request.schoolId()));
            user.setSchool(school);
        }

        if (request.avatarMediaAssetId() != null) {
            MediaAvatarBindingService bindingService = mediaAvatarBindingServiceProvider.getIfAvailable();
            if (bindingService == null) {
                throw new BadRequestException("Chức năng tải ảnh đại diện hiện đang tạm tắt");
            }
            String resolvedAvatarUrl = bindingService.bindAvatar(user.getId(), request.avatarMediaAssetId());
            user.setAvatarUrl(resolvedAvatarUrl);
        }

        userRepository.save(user);
        log.info("[AccountService] User {} updated profile: fullName='{}', schoolId='{}', avatarUpdated={}",
                user.getId(), user.getFullName(),
                user.getSchool() != null ? user.getSchool().getId() : null,
                request.avatarMediaAssetId() != null);

        return toMyProfileResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UserSearchItemResponse> searchUsers(
            String query,
            UUID schoolId,
            int page,
            int size,
            UserPrincipal currentUser
    ) {
        String trimmed = query != null ? query.trim() : "";
        if (trimmed.length() > 100) {
            trimmed = trimmed.substring(0, 100);
        }
        String rawQuery = trimmed.isEmpty() ? null : trimmed;
        String escapedQuery = rawQuery != null ? escapeLikePattern(rawQuery) : null;

        int safeSize = Math.min(Math.max(1, size), MAX_SEARCH_PAGE_SIZE);
        Pageable pageable = PageRequest.of(Math.max(0, page), safeSize);
        UUID excludeUserId = currentUser != null ? currentUser.getId() : null;

        Page<UserRepository.UserSearchRow> resultPage = userRepository.searchActiveUsers(
                rawQuery, escapedQuery, schoolId, excludeUserId, pageable
        );

        List<UserSearchItemResponse> items = resultPage.getContent().stream()
                .map(row -> UserSearchItemResponse.builder()
                        .id(row.getId())
                        .fullName(row.getFullName())
                        .avatarUrl(row.getAvatarUrl())
                        .schoolId(row.getSchoolId())
                        .schoolName(row.getSchoolName())
                        .verifiedStudent(row.getVerifiedStudent())
                        .reputationScore(row.getReputationScore())
                        .build())
                .toList();

        return PageResponse.<UserSearchItemResponse>builder()
                .items(items)
                .page(resultPage.getNumber())
                .size(resultPage.getSize())
                .totalItems(resultPage.getTotalElements())
                .totalPages(resultPage.getTotalPages())
                .hasNext(resultPage.hasNext())
                .hasPrevious(resultPage.hasPrevious())
                .build();
    }

    private MyProfileResponse toMyProfileResponse(User user) {
        long totalListings = marketPostRepository.countActiveListingsBySellerId(user.getId());
        long soldListings = marketPostRepository.countSoldListingsBySellerId(user.getId());
        long hiddenListings = marketPostRepository.countHiddenListingsBySellerId(user.getId());

        UUID schoolId = user.getSchool() != null ? user.getSchool().getId() : null;
        String schoolName = user.getSchool() != null ? user.getSchool().getName() : null;

        return MyProfileResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .avatarUrl(user.getAvatarUrl())
                .reputationScore(user.getReputationScore())
                .verifiedStudent(user.getVerifiedStudent())
                .schoolId(schoolId)
                .schoolName(schoolName)
                .joinedAt(user.getCreatedAt())
                .verificationStatus("NONE")
                .totalListings(totalListings)
                .soldListings(soldListings)
                .hiddenListings(hiddenListings)
                .build();
    }

    private String escapeLikePattern(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
