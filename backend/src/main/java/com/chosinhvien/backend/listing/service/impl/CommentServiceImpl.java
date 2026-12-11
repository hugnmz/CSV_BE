package com.chosinhvien.backend.listing.service.impl;

import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.http.PageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.utils.HtmlSanitizerUtil;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.dto.request.CreateCommentRequest;
import com.chosinhvien.backend.listing.dto.request.UpdateCommentRequest;
import com.chosinhvien.backend.listing.dto.response.CommentDeleteResponse;
import com.chosinhvien.backend.listing.dto.response.CommentResponse;
import com.chosinhvien.backend.listing.entity.Comment;
import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.mapper.ListingMapper;
import com.chosinhvien.backend.listing.repository.CommentRepository;
import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.listing.service.CommentService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CommentServiceImpl implements CommentService {

    private static final int MAX_PAGE_SIZE = 50;

    private final CommentRepository commentRepository;
    private final MarketPostRepository marketPostRepository;
    private final UserRepository userRepository;
    private final ListingMapper listingMapper;

    @Override
    @Transactional
    public CommentResponse createComment(UUID listingId, CreateCommentRequest request, UserPrincipal currentUser) {
        MarketPost post = marketPostRepository.findById(listingId)
                .orElseThrow(() -> new NotFoundException("MarketPost", "id", listingId));

        if (post.getStatus() == MarketPostStatus.HIDDEN || post.getStatus() == MarketPostStatus.DELETED) {
            throw new BadRequestException("Không thể bình luận trên bài đăng đang ẩn hoặc đã xóa");
        }

        User author = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new NotFoundException("User", "id", currentUser.getId()));

        Comment parent = null;
        Comment replyToComment = null;
        User replyToAuthor = null;
        short depth = 0;

        if (request.getParentId() != null) {
            Comment target = commentRepository.findByIdWithRelations(request.getParentId())
                    .orElseThrow(() -> new NotFoundException("Comment", "id", request.getParentId()));

            if (!target.getMarketPost().getId().equals(listingId)) {
                throw new BadRequestException("Bình luận cha không thuộc tin đăng này");
            }
            if (Boolean.TRUE.equals(target.getIsDeleted())) {
                throw new BadRequestException("Không thể trả lời bình luận đã bị xóa");
            }

            short targetDepth = target.getDepth() != null ? target.getDepth() : 0;
            if (targetDepth < Comment.MAX_DEPTH) {
                parent = target;
                depth = (short) (targetDepth + 1);
            } else {
                // Tầng 2 là tối đa (giống Facebook): gắn cùng cha tầng 1 nhưng vẫn giữ replyToAuthor chính xác
                parent = target.getParent() != null ? target.getParent() : target;
                depth = Comment.MAX_DEPTH;
            }
            replyToComment = target;
            replyToAuthor = target.getAuthor();
        }

        String sanitized = HtmlSanitizerUtil.sanitize(request.getContent().trim());
        if (sanitized.isBlank()) {
            throw new BadRequestException("Nội dung bình luận không hợp lệ");
        }

        Comment comment = Comment.builder()
                .marketPost(post)
                .author(author)
                .content(sanitized)
                .parent(parent)
                .depth(depth)
                .replyToComment(replyToComment)
                .replyToAuthor(replyToAuthor)
                .isDeleted(false)
                .build();

        Comment saved = commentRepository.save(comment);
        CommentResponse response = listingMapper.toCommentResponse(saved);
        response.setReplyCount(0L);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> getRootComments(UUID listingId, int page, int size) {
        if (!marketPostRepository.existsById(listingId)) {
            throw new NotFoundException("MarketPost", "id", listingId);
        }

        Pageable pageable = PageRequest.of(Math.max(0, page), clampSize(size));
        Page<Comment> rootPage = commentRepository.findVisibleRootComments(listingId, pageable);

        List<CommentResponse> items = mapWithReplyCounts(rootPage.getContent(), true);
        return PageResponse.<CommentResponse>builder()
                .items(items)
                .page(rootPage.getNumber())
                .size(rootPage.getSize())
                .totalItems(rootPage.getTotalElements())
                .totalPages(rootPage.getTotalPages())
                .hasNext(rootPage.hasNext())
                .hasPrevious(rootPage.hasPrevious())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> getReplies(UUID listingId, UUID parentId, int page, int size) {
        Comment parent = commentRepository.findById(parentId)
                .orElseThrow(() -> new NotFoundException("Comment", "id", parentId));

        if (!parent.getMarketPost().getId().equals(listingId)) {
            throw new BadRequestException("Bình luận cha không thuộc tin đăng này");
        }

        Pageable pageable = PageRequest.of(Math.max(0, page), clampSize(size));
        Page<Comment> replyPage = commentRepository.findVisibleRepliesByParentId(listingId, parentId, pageable);

        // Node tầng 2 (khi parent.depth >= 1) không thể có con tiếp theo nên bỏ qua query đếm
        short parentDepth = parent.getDepth() != null ? parent.getDepth() : 0;
        boolean loadChildCounts = parentDepth < Comment.MAX_DEPTH - 1;
        List<CommentResponse> items = mapWithReplyCounts(replyPage.getContent(), loadChildCounts);

        return PageResponse.<CommentResponse>builder()
                .items(items)
                .page(replyPage.getNumber())
                .size(replyPage.getSize())
                .totalItems(replyPage.getTotalElements())
                .totalPages(replyPage.getTotalPages())
                .hasNext(replyPage.hasNext())
                .hasPrevious(replyPage.hasPrevious())
                .build();
    }

    @Override
    @Transactional
    public CommentResponse updateComment(UUID listingId, UUID commentId, UpdateCommentRequest request, UserPrincipal currentUser) {
        Comment comment = commentRepository.findByIdWithRelations(commentId)
                .orElseThrow(() -> new NotFoundException("Comment", "id", commentId));

        if (!comment.getMarketPost().getId().equals(listingId)) {
            throw new BadRequestException("Bình luận không thuộc tin đăng này");
        }
        if (Boolean.TRUE.equals(comment.getIsDeleted())) {
            throw new BadRequestException("Không thể chỉnh sửa bình luận đã bị xóa");
        }
        if (!comment.getAuthor().getId().equals(currentUser.getId())) {
            throw new ForbiddenException("Bạn không có quyền chỉnh sửa bình luận này");
        }

        String sanitized = HtmlSanitizerUtil.sanitize(request.content().trim());
        if (sanitized.isBlank()) {
            throw new BadRequestException("Nội dung bình luận không hợp lệ");
        }

        comment.setContent(sanitized);
        Comment saved = commentRepository.save(comment);

        CommentResponse response = listingMapper.toCommentResponse(saved);
        short depth = saved.getDepth() != null ? saved.getDepth() : 0;
        if (depth < Comment.MAX_DEPTH) {
            Map<UUID, Long> counts = fetchReplyCounts(List.of(saved.getId()));
            response.setReplyCount(counts.getOrDefault(saved.getId(), 0L));
        } else {
            response.setReplyCount(0L);
        }
        return response;
    }

    @Override
    @Transactional
    public CommentDeleteResponse deleteComment(UUID listingId, UUID commentId, UserPrincipal currentUser) {
        Comment comment = commentRepository.findByIdWithRelations(commentId)
                .orElseThrow(() -> new NotFoundException("Comment", "id", commentId));

        if (!comment.getMarketPost().getId().equals(listingId)) {
            throw new BadRequestException("Bình luận không thuộc tin đăng này");
        }

        boolean isAuthor = comment.getAuthor().getId().equals(currentUser.getId());
        boolean isPostOwner = comment.getMarketPost().getSeller().getId().equals(currentUser.getId());
        boolean isAdmin = currentUser.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));

        if (!isAuthor && !isPostOwner && !isAdmin) {
            throw new ForbiddenException("Bạn không có quyền xóa bình luận này");
        }

        if (!Boolean.TRUE.equals(comment.getIsDeleted())) {
            comment.setIsDeleted(true);
            commentRepository.save(comment);
        }

        boolean hasReplies = commentRepository.hasVisibleDescendants(commentId);
        return new CommentDeleteResponse(commentId, hasReplies);
    }

    private List<CommentResponse> mapWithReplyCounts(List<Comment> comments, boolean loadChildCounts) {
        if (comments.isEmpty()) {
            return List.of();
        }
        Map<UUID, Long> replyCounts = loadChildCounts
                ? fetchReplyCounts(comments.stream().map(Comment::getId).toList())
                : Map.of();

        return comments.stream()
                .map(c -> {
                    CommentResponse dto = listingMapper.toCommentResponse(c);
                    dto.setReplyCount(replyCounts.getOrDefault(c.getId(), 0L));
                    return dto;
                })
                .toList();
    }

    private Map<UUID, Long> fetchReplyCounts(List<UUID> parentIds) {
        if (parentIds.isEmpty()) {
            return Map.of();
        }
        return commentRepository.countVisibleDirectRepliesByParentIds(parentIds).stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> (Long) row[1]
                ));
    }

    private int clampSize(int size) {
        if (size <= 0) {
            return 15;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }
}
