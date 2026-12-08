package com.chosinhvien.backend.listing.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.dto.request.CreateCommentRequest;
import com.chosinhvien.backend.listing.dto.response.CommentResponse;
import com.chosinhvien.backend.listing.service.ListingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/listings/{listingId}/comments")
@RequiredArgsConstructor
@Tag(name = "4. Listing Comments", description = "APIs Bình luận công khai trên tin đăng (UC-23)")
public class CommentController {

    private final ListingService listingService;

    @PostMapping
    @Operation(summary = "UC-23: Đăng bình luận mới", description = "Yêu cầu đăng nhập. Tự động sanitize loại bỏ script XSS (BR-14).")
    public ResponseEntity<ApiResponse<CommentResponse>> createComment(
            @PathVariable UUID listingId,
            @Valid @RequestBody CreateCommentRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
            ){
        CommentResponse response = listingService.createComment(listingId, request, currentUser);

        return ResponseBuilder.created(response);
    }

    @GetMapping
    @Operation(summary = "UC-23: Lấy danh sách bình luận", description = "Công khai. Trả về danh sách bình luận của tin đăng.")
    public ResponseEntity<ApiResponse<PageResponse<CommentResponse>>> getComments(
            @PathVariable UUID listingId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResponse<CommentResponse> response = listingService.getComments(listingId, page, size);
        return ResponseBuilder.ok(response);
    }

}
