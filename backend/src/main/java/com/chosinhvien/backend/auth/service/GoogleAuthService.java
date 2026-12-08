package com.chosinhvien.backend.auth.service;

import com.chosinhvien.backend.auth.dto.request.GoogleUserInfo;

public interface GoogleAuthService {

    String getGoogleAuthorizationUrl();

    GoogleUserInfo getGoogleUserInfo(String code);

}
