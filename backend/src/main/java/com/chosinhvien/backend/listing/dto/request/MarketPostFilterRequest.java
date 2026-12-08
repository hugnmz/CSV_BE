package com.chosinhvien.backend.listing.dto.request;

import com.chosinhvien.backend.listing.common.MarketPostStatus;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketPostFilterRequest {

    private String keyword;
    private UUID categoryId;
    private UUID schoolId;
    private UUID locationId;
    private BigDecimal minPrice;
    private BigDecimal maxPrice;
    private String courseCode;
    private MarketPostStatus status;

    @Builder.Default
    private String cursor = null;

    @Builder.Default
    private Integer limit = 20;

    @Builder.Default
    private String sortBy = "createdAt";

    @Builder.Default
    private String sortDirection = "DESC";
}
