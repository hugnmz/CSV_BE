package com.chosinhvien.backend.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GoogleCallbackRequest {

    @NotBlank(message = "Authorization code không được để trống")
    private String code;

    private String redirectUri;
}
