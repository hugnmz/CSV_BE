package com.chosinhvien.backend.account.service;

import com.chosinhvien.backend.account.dto.request.UpdateProfileRequest;
import com.chosinhvien.backend.account.dto.response.MyProfileResponse;
import com.chosinhvien.backend.account.dto.response.PublicProfileResponse;
import com.chosinhvien.backend.account.dto.response.UserSearchItemResponse;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;

import java.util.UUID;

public interface AccountService {

    PublicProfileResponse getPublicProfile(UUID userId);

    MyProfileResponse getMyProfile(UUID userId);

    MyProfileResponse updateMyProfile(UpdateProfileRequest request, UserPrincipal userPrincipal);

    PageResponse<UserSearchItemResponse> searchUsers(
            String query,
            UUID schoolId,
            int page,
            int size,
            UserPrincipal currentUser
    );
}
