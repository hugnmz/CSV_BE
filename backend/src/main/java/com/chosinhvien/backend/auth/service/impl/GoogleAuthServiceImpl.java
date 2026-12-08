package com.chosinhvien.backend.auth.service.impl;

import com.chosinhvien.backend.auth.dto.request.GoogleUserInfo;
import com.chosinhvien.backend.auth.service.GoogleAuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import com.chosinhvien.backend.common.exception.BadRequestException;

import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class GoogleAuthServiceImpl implements GoogleAuthService {

    @Value("${google.oauth.client-id}")
    private String clientId;

    @Value("${google.oauth.client-secret}")
    private String clientSecret;

    @Value("${google.oauth.redirect-uri}")
    private String redirectUri;

    private static final String TOKEN_URI = "https://oauth2.googleapis.com/token";
    private static final String USERINFO_URI = "https://www.googleapis.com/oauth2/v3/userinfo";
    private final RestClient restClient = RestClient.create();

    /*
     UriComponentsBuilder để ghép các info cấu hình thành URL chuyển hướng sang trang login Google
     */
    @Override
    public String getGoogleAuthorizationUrl() {

        return UriComponentsBuilder
                .fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
                .queryParam("client_id", clientId)
                .queryParam("redirect_uri", redirectUri)
                .queryParam("response_type", "code")
                .queryParam("scope", "openid email profile")
                .toUriString();
    }

    /*
    Lấy ra thông tin user từ google.
     */

    @Override
    public GoogleUserInfo getGoogleUserInfo(String code) {
        String accessToken = exchangeCodeForAccessToken(code);
        return fetchUserProfile(accessToken);
    }
    
    
    // lấy access token từ code
    private String exchangeCodeForAccessToken(String code){
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();

        formData.add("code", code);
        formData.add("client_id", clientId);
        formData.add("client_secret", clientSecret);
        formData.add("redirect_uri", redirectUri);
        formData.add("grant_type", "authorization_code");

        Map<String, Object> response;
        try {
            response = restClient.post()
                    .uri(TOKEN_URI)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formData)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});
        } catch (RestClientException e) {
            log.warn("Google token exchange failed: {}", e.getMessage());
            throw new BadRequestException("Mã xác thực Google không hợp lệ hoặc đã hết hạn");
        }

        if(response == null || response.get("access_token") == null){
            throw new BadRequestException("Không lấy được access_token từ Google");
        }

        return response.get("access_token").toString();
    }

    
    // lấy thông tin user infor từ
    private GoogleUserInfo fetchUserProfile(String accessToken){
        GoogleUserInfo userInfo;
        try {
            userInfo = restClient.get()
                    .uri(USERINFO_URI)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(GoogleUserInfo.class);
        } catch (RestClientException e) {
            log.warn("Google userinfo failed: {}", e.getMessage());
            throw new BadRequestException("Không lấy được thông tin user từ Google");
        }

        if (userInfo == null) {
            throw new BadRequestException("Không lấy được thông tin user từ Google");
        }

        return userInfo;
    }

}
