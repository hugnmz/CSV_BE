package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.auth.common.UserStatus;
import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.dto.request.CreateCommentRequest;
import com.chosinhvien.backend.listing.dto.request.UpdateCommentRequest;
import com.chosinhvien.backend.listing.dto.response.AuthorSummaryResponse;
import com.chosinhvien.backend.listing.dto.response.CommentDeleteResponse;
import com.chosinhvien.backend.listing.dto.response.CommentResponse;
import com.chosinhvien.backend.listing.entity.Comment;
import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.mapper.ListingMapper;
import com.chosinhvien.backend.listing.repository.CommentRepository;
import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.listing.service.impl.CommentServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CommentServiceImplTest {

    @Mock private CommentRepository commentRepository;
    @Mock private MarketPostRepository marketPostRepository;
    @Mock private UserRepository userRepository;
    @Mock private ListingMapper listingMapper;

    private CommentServiceImpl commentService;

    @BeforeEach
    void setUp() {
        commentService = new CommentServiceImpl(commentRepository, marketPostRepository, userRepository, listingMapper);
    }

    @Test
    void createComment_replyToDepth2_staysAtDepth2AndKeepsReplyToAuthor() {
        UUID postId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID level1Id = UUID.randomUUID();
        UUID level2Id = UUID.randomUUID();

        MarketPost post = new MarketPost();
        post.setId(postId);
        post.setStatus(MarketPostStatus.ACTIVE);

        User currentAuthor = new User();
        currentAuthor.setId(userId);
        currentAuthor.setFullName("Người trả lời");

        User targetAuthor = new User();
        targetAuthor.setId(UUID.randomUUID());
        targetAuthor.setFullName("Mị Hằng");

        Comment level1 = Comment.builder().marketPost(post).depth((short) 1).isDeleted(false).build();
        level1.setId(level1Id);

        Comment level2Target = Comment.builder()
                .marketPost(post)
                .parent(level1)
                .author(targetAuthor)
                .depth((short) 2)
                .isDeleted(false)
                .build();
        level2Target.setId(level2Id);

        when(marketPostRepository.findById(postId)).thenReturn(Optional.of(post));
        when(userRepository.findById(userId)).thenReturn(Optional.of(currentAuthor));
        when(commentRepository.findByIdWithRelations(level2Id)).thenReturn(Optional.of(level2Target));
        when(commentRepository.save(any(Comment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(listingMapper.toCommentResponse(any(Comment.class))).thenAnswer(inv -> {
            Comment c = inv.getArgument(0);
            return CommentResponse.builder()
                    .parentId(c.getParent().getId())
                    .depth(c.getDepth())
                    .replyToAuthor(AuthorSummaryResponse.builder()
                            .id(c.getReplyToAuthor().getId())
                            .fullName(c.getReplyToAuthor().getFullName())
                            .build())
                    .build();
        });

        UserPrincipal principal = new UserPrincipal(userId, "u@test.vn", "Người trả lời", UserStatus.ACTIVE, List.of());
        CreateCommentRequest req = CreateCommentRequest.builder()
                .content("Đồng ý luôn")
                .parentId(level2Id)
                .build();

        CommentResponse res = commentService.createComment(postId, req, principal);

        ArgumentCaptor<Comment> captor = ArgumentCaptor.forClass(Comment.class);
        verify(commentRepository).save(captor.capture());
        Comment saved = captor.getValue();

        assertEquals((short) 2, saved.getDepth());
        assertEquals(level1Id, saved.getParent().getId());
        assertEquals(level2Id, saved.getReplyToComment().getId());
        assertEquals(targetAuthor.getId(), saved.getReplyToAuthor().getId());
        assertEquals((short) 2, res.getDepth());
        assertEquals("Mị Hằng", res.getReplyToAuthor().getFullName());
    }

    @Test
    void createComment_onHiddenPost_throwsBadRequest() {
        UUID postId = UUID.randomUUID();
        MarketPost post = new MarketPost();
        post.setId(postId);
        post.setStatus(MarketPostStatus.HIDDEN);

        when(marketPostRepository.findById(postId)).thenReturn(Optional.of(post));

        UserPrincipal principal = new UserPrincipal(UUID.randomUUID(), "u@test.vn", "User", UserStatus.ACTIVE, List.of());
        CreateCommentRequest req = CreateCommentRequest.builder().content("Xin chào").build();

        assertThrows(BadRequestException.class, () -> commentService.createComment(postId, req, principal));
        verify(commentRepository, never()).save(any());
    }

    @Test
    void updateComment_byNonAuthor_throwsForbidden() {
        UUID postId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();

        MarketPost post = new MarketPost();
        post.setId(postId);
        User author = new User();
        author.setId(UUID.randomUUID());

        Comment comment = Comment.builder().marketPost(post).author(author).content("Old").isDeleted(false).build();
        comment.setId(commentId);

        when(commentRepository.findByIdWithRelations(commentId)).thenReturn(Optional.of(comment));

        UserPrincipal intruder = new UserPrincipal(UUID.randomUUID(), "other@test.vn", "Other", UserStatus.ACTIVE, List.of());
        assertThrows(ForbiddenException.class,
                () -> commentService.updateComment(postId, commentId, new UpdateCommentRequest("Hacked"), intruder));
    }

    @Test
    void deleteComment_withVisibleReplies_softDeletesAndReportsHasRepliesTrue() {
        UUID postId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();

        User author = new User();
        author.setId(authorId);
        MarketPost post = new MarketPost();
        post.setId(postId);
        post.setSeller(author);

        Comment comment = Comment.builder().marketPost(post).author(author).content("Root").isDeleted(false).build();
        comment.setId(commentId);

        when(commentRepository.findByIdWithRelations(commentId)).thenReturn(Optional.of(comment));
        when(commentRepository.hasVisibleDescendants(commentId)).thenReturn(true);

        UserPrincipal principal = new UserPrincipal(authorId, "a@test.vn", "Author", UserStatus.ACTIVE, List.of());
        CommentDeleteResponse res = commentService.deleteComment(postId, commentId, principal);

        assertTrue(Boolean.TRUE.equals(comment.getIsDeleted()));
        assertTrue(res.hasReplies());
        verify(commentRepository).save(comment);
    }
}
