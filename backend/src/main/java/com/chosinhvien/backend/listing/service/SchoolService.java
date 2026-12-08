package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.http.CursorPageResponse;

import java.util.List;
import java.util.UUID;

public interface SchoolService {
    CursorPageResponse<UserProfileResponse> findUserWithSchoolIds(UserPrincipal userPrincipal, String cursor, int limit);}
