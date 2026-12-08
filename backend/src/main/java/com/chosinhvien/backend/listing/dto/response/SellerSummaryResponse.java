package com.chosinhvien.backend.listing.dto.response;

import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SellerSummaryResponse {

    private UUID id;
    private String fullName;
    private String avatarUrl;
    private Double reputationScore;
    private Boolean verifiedStudent;
}
