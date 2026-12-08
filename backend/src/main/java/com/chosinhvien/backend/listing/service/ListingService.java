package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.dto.request.*;
import com.chosinhvien.backend.listing.dto.response.CommentResponse;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.listing.dto.response.MarketPostDetailResponse;
import com.chosinhvien.backend.listing.dto.response.MarketPostSummaryResponse;
import jakarta.validation.Valid;

import java.util.UUID;

public interface ListingService {
    MarketPostDetailResponse createListing(CreateMarketPostRequest request, UserPrincipal user);

    PageResponse<MarketPostSummaryResponse> getSellerListings(UUID sellerId, int page, int size);

    MarketPostDetailResponse getListingDetail(UUID id, UserPrincipal currUser, String clientIp,String userAgent);

    MarketPostDetailResponse updateListing(UUID id, UpdateMarketPostRequest request, UserPrincipal currentUser);

    void deleteListing(UUID id, UserPrincipal currentUser);

    MarketPostDetailResponse markAsSold(UUID id,  MarkSoldRequest request, UserPrincipal currentUser);

    CursorPageResponse<MarketPostSummaryResponse> searchAndFilterListings(MarketPostFilterRequest filter);

    CommentResponse createComment(UUID id,  CreateCommentRequest request, UserPrincipal currentUser);


    PageResponse<CommentResponse> getComments(UUID listingId, int page, int size);

}
