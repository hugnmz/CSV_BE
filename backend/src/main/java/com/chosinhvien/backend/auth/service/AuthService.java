package com.chosinhvien.backend.auth.service;

import com.chosinhvien.backend.auth.dto.response.AuthResponse;
import com.chosinhvien.backend.auth.dto.request.GoogleCallbackRequest;
import com.chosinhvien.backend.auth.dto.request.TokenRefreshRequest;
import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;

public interface AuthService {
    AuthResponse loginWithGoogle(GoogleCallbackRequest request);

    AuthResponse refreshtoken(TokenRefreshRequest request);

    void logout(String refreshToken);

    UserProfileResponse getCurrentUserProfile(UserPrincipal currentUser);
}
