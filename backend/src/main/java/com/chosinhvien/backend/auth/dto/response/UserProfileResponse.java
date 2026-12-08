package com.chosinhvien.backend.auth.dto.response;

import lombok.*;

import java.util.Set;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserProfileResponse {

    private UUID id;
    private String email;
    private String fullName;
    private String avatarUrl;
    private Double reputationScore;
    private Boolean verifiedStudent;
    private String status;
    private Set<String> roles;
    private String schoolCode;
    private String schoolName;
}
