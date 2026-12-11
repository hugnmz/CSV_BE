package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.auth.dto.response.UserProfileResponse;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.dto.response.SchoolResponse;

import java.util.List;

public interface SchoolService {
    CursorPageResponse<UserProfileResponse> findUserWithSchoolIds(UserPrincipal userPrincipal, String cursor, int limit);

    List<SchoolResponse> getAllSchools();
}
