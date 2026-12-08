package com.chosinhvien.backend.listing.dto.response;

import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthorSummaryResponse {

    private UUID id;
    private String fullName;
    private String avatarUrl;
}
