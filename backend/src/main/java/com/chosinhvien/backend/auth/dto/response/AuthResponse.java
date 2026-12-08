package com.chosinhvien.backend.auth.dto.response;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthResponse {

    private String accessToken;

    /** Không trả trong JSON body; controller đặt vào HttpOnly cookie. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String refreshToken;

    @Builder.Default
    private String tokenType = "Bearer";

    private Long expiresIn;

    private UserProfileResponse user;
}
