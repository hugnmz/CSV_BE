package com.chosinhvien.backend.listing.controller;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.dto.request.CreateCommentRequest;
import com.chosinhvien.backend.listing.dto.request.UpdateCommentRequest;
import com.chosinhvien.backend.listing.dto.response.CommentDeleteResponse;
import com.chosinhvien.backend.listing.dto.response.CommentResponse;
import com.chosinhvien.backend.listing.service.CommentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/listings/{listingId}/comments")
@RequiredArgsConstructor
@Tag(name = "4. Listing Comments", description = "APIs Bình luận công khai 3 cấp lazy-load trên tin đăng (UC-23)")
public class CommentController {

    private final CommentService commentService;

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "UC-23: Đăng bình luận / phản hồi mới", description = "Hỗ trợ tối đa 3 tầng (depth 0..2), tự động sanitize XSS (BR-14).")
    public ResponseEntity<ApiResponse<CommentResponse>> createComment(
            @PathVariable UUID listingId,
            @Valid @RequestBody CreateCommentRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        CommentResponse response = commentService.createComment(listingId, request, currentUser);
        return ResponseBuilder.created(response);
    }

    @GetMapping
    @Operation(summary = "UC-23: Lấy danh sách bình luận gốc (tầng 0)", description = "Công khai. Trả về bình luận gốc kèm replyCount để lazy-load từng tầng.")
    public ResponseEntity<ApiResponse<PageResponse<CommentResponse>>> getComments(
            @PathVariable UUID listingId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size
    ) {
        PageResponse<CommentResponse> response = commentService.getRootComments(listingId, page, size);
        return ResponseBuilder.ok(response);
    }

    @GetMapping("/{parentId}/replies")
    @Operation(summary = "UC-23: Lazy-load phản hồi trực tiếp của một bình luận", description = "Công khai. Trả về con trực tiếp kèm replyCount của tầng tiếp theo.")
    public ResponseEntity<ApiResponse<PageResponse<CommentResponse>>> getReplies(
            @PathVariable UUID listingId,
            @PathVariable UUID parentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        PageResponse<CommentResponse> response = commentService.getReplies(listingId, parentId, page, size);
        return ResponseBuilder.ok(response);
    }

    @PatchMapping("/{commentId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "UC-23: Chỉnh sửa bình luận", description = "Chỉ tác giả bình luận mới có quyền sửa.")
    public ResponseEntity<ApiResponse<CommentResponse>> updateComment(
            @PathVariable UUID listingId,
            @PathVariable UUID commentId,
            @Valid @RequestBody UpdateCommentRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        CommentResponse response = commentService.updateComment(listingId, commentId, request, currentUser);
        return ResponseBuilder.ok(response);
    }

    @DeleteMapping("/{commentId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "UC-23: Xóa bình luận", description = "Tác giả, chủ bài đăng hoặc Admin được xóa. Nếu còn phản hồi con sẽ giữ placeholder.")
    public ResponseEntity<ApiResponse<CommentDeleteResponse>> deleteComment(
            @PathVariable UUID listingId,
            @PathVariable UUID commentId,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        CommentDeleteResponse response = commentService.deleteComment(listingId, commentId, currentUser);
        return ResponseBuilder.ok(response);
    }
}
