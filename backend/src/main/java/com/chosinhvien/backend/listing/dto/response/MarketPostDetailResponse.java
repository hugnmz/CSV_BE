package com.chosinhvien.backend.listing.dto.response;

import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.dto.request.TextbookDetailDto;
import com.chosinhvien.backend.media.dto.response.MediaAssetResponse;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketPostDetailResponse {

    private UUID id;
    private String title;
    private String description;
    private BigDecimal price;
    private MarketPostStatus status;
    private Long viewCount;
    private Long version;
    private Instant createdAt;
    private Instant updatedAt;

    private SellerSummaryResponse seller;
    private CategoryResponse category;
    private LocationResponse location;
    private List<MediaAssetResponse> mediaAssets;
    private TextbookDetailDto textbookDetail;
}
