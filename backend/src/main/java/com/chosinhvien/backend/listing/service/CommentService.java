package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.dto.request.CreateCommentRequest;
import com.chosinhvien.backend.listing.dto.request.UpdateCommentRequest;
import com.chosinhvien.backend.listing.dto.response.CommentDeleteResponse;
import com.chosinhvien.backend.listing.dto.response.CommentResponse;

import java.util.UUID;

public interface CommentService {

    CommentResponse createComment(UUID listingId, CreateCommentRequest request, UserPrincipal currentUser);

    PageResponse<CommentResponse> getRootComments(UUID listingId, int page, int size);

    PageResponse<CommentResponse> getReplies(UUID listingId, UUID parentId, int page, int size);

    CommentResponse updateComment(UUID listingId, UUID commentId, UpdateCommentRequest request, UserPrincipal currentUser);

    CommentDeleteResponse deleteComment(UUID listingId, UUID commentId, UserPrincipal currentUser);
}
