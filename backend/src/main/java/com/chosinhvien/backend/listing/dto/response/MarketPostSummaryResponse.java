package com.chosinhvien.backend.listing.dto.response;

import com.chosinhvien.backend.listing.common.MarketPostStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketPostSummaryResponse {

    private UUID id;
    private String title;
    private String description;
    private BigDecimal price;
    private MarketPostStatus status;
    private String thumbnailUrl;
    private Instant createdAt;
    private Long viewCount;
    private Long commentCount;

    private UUID sellerId;
    private String sellerName;
    private String sellerAvatarUrl;
    private Double sellerReputationScore;

    private String schoolName;
    private String categoryName;
    private Boolean isTextbook;
    private String courseCode;
}
