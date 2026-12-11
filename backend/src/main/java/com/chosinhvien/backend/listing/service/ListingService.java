package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.dto.request.*;
import com.chosinhvien.backend.listing.dto.response.MarketPostDetailResponse;
import com.chosinhvien.backend.listing.dto.response.MarketPostSummaryResponse;

import java.util.UUID;

public interface ListingService {
    MarketPostDetailResponse createListing(CreateMarketPostRequest request, UserPrincipal user);

    PageResponse<MarketPostSummaryResponse> getSellerListings(
            UUID sellerId,
            MarketPostStatus status,
            int page,
            int size,
            UserPrincipal currentUser
    );

    MarketPostDetailResponse getListingDetail(UUID id, UserPrincipal currUser, String clientIp, String userAgent);

    MarketPostDetailResponse updateListing(UUID id, UpdateMarketPostRequest request, UserPrincipal currentUser);

    void deleteListing(UUID id, UserPrincipal currentUser);

    MarketPostDetailResponse markAsSold(UUID id, MarkSoldRequest request, UserPrincipal currentUser);

    CursorPageResponse<MarketPostSummaryResponse> searchAndFilterListings(MarketPostFilterRequest filter);
}
