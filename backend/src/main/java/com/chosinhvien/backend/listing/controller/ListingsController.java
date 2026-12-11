package com.chosinhvien.backend.listing.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.dto.request.CreateMarketPostRequest;
import com.chosinhvien.backend.listing.dto.request.MarkSoldRequest;
import com.chosinhvien.backend.listing.dto.request.MarketPostFilterRequest;
import com.chosinhvien.backend.listing.dto.request.UpdateMarketPostRequest;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.listing.dto.response.MarketPostDetailResponse;
import com.chosinhvien.backend.listing.dto.response.MarketPostSummaryResponse;
import com.chosinhvien.backend.listing.service.ListingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/listings")
@Slf4j
@Tag(name = "2. Listing", description = "")
public class ListingsController {

    private final ListingService listingService;

    @PostMapping
    @Operation(summary = "UC-09: Đăng tin mới", description = "Yêu cầu đăng nhập. Tạo tin đăng bán/trao đổi sản phẩm mới.")
    public ResponseEntity<ApiResponse<MarketPostDetailResponse>> createListing(
            @Valid @RequestBody CreateMarketPostRequest request,
            @AuthenticationPrincipal UserPrincipal userPrincipal
            ){
        log.info("REST request to create listing by user: {}", userPrincipal.getId());
        MarketPostDetailResponse marketPostDetailResponse = listingService.createListing(request, userPrincipal);
        return ResponseBuilder.created(marketPostDetailResponse);
    }


    @GetMapping("/users/{sellerId}")
    @Operation(summary = "UC-10: Xem danh sách tin đăng theo người bán", description = "Công khai cho ACTIVE/SOLD. Trạng thái HIDDEN chỉ dành cho chính chủ hoặc Admin.")
    public ResponseEntity<ApiResponse<PageResponse<MarketPostSummaryResponse>>> getSellerListings(
            @PathVariable UUID sellerId,
            @RequestParam(defaultValue = "ACTIVE") MarketPostStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal currentUser
    ){
        PageResponse<MarketPostSummaryResponse> response = listingService.getSellerListings(sellerId, status, page, size, currentUser);
        return ResponseBuilder.ok(response);
    }

    @GetMapping("/{id}")
    @Operation(summary = "UC-11: Xem chi tiết tin đăng", description = "Công khai. Tăng lượt xem (tích hợp Redis Dedup 30m chống F5/Bot).")
    public ResponseEntity<ApiResponse<MarketPostDetailResponse>>getDetail(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal currentUser,
            HttpServletRequest request
    ){
        String clientIp = request.getRemoteAddr();
        String userAgent = request.getHeader("User-Agent");
        MarketPostDetailResponse response = listingService.getListingDetail(id, currentUser, clientIp, userAgent);
        return ResponseBuilder.ok(response);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "UC-12: Cập nhật tin đăng", description = "Yêu cầu chính chủ tin đăng. Kiểm soát version Optimistic Locking BR-08.")
    public ResponseEntity<ApiResponse<MarketPostDetailResponse>> updateListing(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateMarketPostRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
            ){
        log.info("REST request to update listing: {} by user: {}", id, currentUser.getId());
        MarketPostDetailResponse response = listingService.updateListing(id, request, currentUser);
        return ResponseBuilder.ok(response);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "UC-13: Xóa tin đăng", description = "Yêu cầu chính chủ tin đăng hoặc Admin. Chuyển trạng thái ẩn (Soft Delete).")
    public ResponseEntity<ApiResponse<String>> deleteListing(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal currentUser
    ){
        log.info("REST request to delete listing: {} by user: {}", id, currentUser.getId());
        listingService.deleteListing(id, currentUser);
        return ResponseBuilder.ok("Xóa tin đăng thành công");
    }

    @PatchMapping("/{id}/mark-sold")
    @Operation(summary = "UC-14: Đánh dấu tin đăng đã bán", description = "Yêu cầu chính chủ tin đăng. Chuyển trạng thái sang SOLD.")
    public ResponseEntity<ApiResponse<MarketPostDetailResponse>> markAsSold(
            @PathVariable UUID id,
            @Valid @RequestBody MarkSoldRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
            ){
        log.info("REST request to mark listing as sold: {} by user: {}", id, currentUser.getId());
        MarketPostDetailResponse response = listingService.markAsSold(id, request, currentUser);
        return ResponseBuilder.ok(response);
    }

    @GetMapping
    @Operation(summary = "UC-15 & UC-16: Tìm kiếm & Lọc tin đăng (Cursor-based Infinite Scroll)")
    public ResponseEntity<ApiResponse<CursorPageResponse<MarketPostSummaryResponse>>> searchAndFilter(
            @ModelAttribute MarketPostFilterRequest filter) {
        log.info("REST request to search and filter listings with cursor: {}", filter.getCursor());
        CursorPageResponse<MarketPostSummaryResponse> response = listingService.searchAndFilterListings(filter);
        return ResponseBuilder.ok(response);
    }

}
