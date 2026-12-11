package com.chosinhvien.backend.listing.repository;

import com.chosinhvien.backend.listing.entity.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CommentRepository extends JpaRepository<Comment, UUID> {

    @Query("""
        SELECT c FROM Comment c
        JOIN FETCH c.author
        LEFT JOIN FETCH c.parent
        LEFT JOIN FETCH c.replyToAuthor
        JOIN FETCH c.marketPost mp
        JOIN FETCH mp.seller
        WHERE c.id = :id
    """)
    Optional<Comment> findByIdWithRelations(@Param("id") UUID id);

    /**
     * Tải bình luận tầng 0 (root): giữ node chưa xóa HOẶC node đã xóa nhưng vẫn còn con/cháu chưa xóa.
     */
    @Query(
        value = """
            SELECT c FROM Comment c
            JOIN FETCH c.author
            WHERE c.marketPost.id = :marketPostId
              AND c.parent IS NULL
              AND (
                  c.isDeleted = false
                  OR EXISTS (
                      SELECT 1 FROM Comment ch
                      WHERE ch.parent.id = c.id
                        AND (
                            ch.isDeleted = false
                            OR EXISTS (
                                SELECT 1 FROM Comment gc
                                WHERE gc.parent.id = ch.id AND gc.isDeleted = false
                            )
                        )
                  )
              )
            ORDER BY c.createdAt DESC
        """,
        countQuery = """
            SELECT COUNT(c.id) FROM Comment c
            WHERE c.marketPost.id = :marketPostId
              AND c.parent IS NULL
              AND (
                  c.isDeleted = false
                  OR EXISTS (
                      SELECT 1 FROM Comment ch
                      WHERE ch.parent.id = c.id
                        AND (
                            ch.isDeleted = false
                            OR EXISTS (
                                SELECT 1 FROM Comment gc
                                WHERE gc.parent.id = ch.id AND gc.isDeleted = false
                            )
                        )
                  )
              )
        """
    )
    Page<Comment> findVisibleRootComments(@Param("marketPostId") UUID marketPostId, Pageable pageable);

    /**
     * Lazy-load con trực tiếp của một node cha (dùng chung cho tầng 1 và tầng 2).
     */
    @Query(
        value = """
            SELECT c FROM Comment c
            JOIN FETCH c.author
            LEFT JOIN FETCH c.replyToAuthor
            WHERE c.marketPost.id = :marketPostId
              AND c.parent.id = :parentId
              AND (
                  c.isDeleted = false
                  OR EXISTS (
                      SELECT 1 FROM Comment ch
                      WHERE ch.parent.id = c.id AND ch.isDeleted = false
                  )
              )
            ORDER BY c.createdAt ASC
        """,
        countQuery = """
            SELECT COUNT(c.id) FROM Comment c
            WHERE c.marketPost.id = :marketPostId
              AND c.parent.id = :parentId
              AND (
                  c.isDeleted = false
                  OR EXISTS (
                      SELECT 1 FROM Comment ch
                      WHERE ch.parent.id = c.id AND ch.isDeleted = false
                  )
              )
        """
    )
    Page<Comment> findVisibleRepliesByParentId(
            @Param("marketPostId") UUID marketPostId,
            @Param("parentId") UUID parentId,
            Pageable pageable
    );

    /**
     * Batch đếm số con trực tiếp hiển thị được cho tập các node cha (1 query, không N+1).
     */
    @Query("""
        SELECT c.parent.id, COUNT(c.id) FROM Comment c
        WHERE c.parent.id IN :parentIds
          AND (
              c.isDeleted = false
              OR EXISTS (
                  SELECT 1 FROM Comment ch
                  WHERE ch.parent.id = c.id AND ch.isDeleted = false
              )
          )
        GROUP BY c.parent.id
    """)
    List<Object[]> countVisibleDirectRepliesByParentIds(@Param("parentIds") Collection<UUID> parentIds);

    /**
     * Kiểm tra node có còn con/cháu chưa bị xóa không (để quyết định giữ placeholder hay ẩn hẳn sau DELETE).
     */
    @Query("""
        SELECT CASE WHEN COUNT(c.id) > 0 THEN true ELSE false END
        FROM Comment c
        WHERE c.parent.id = :commentId
          AND (
              c.isDeleted = false
              OR EXISTS (
                  SELECT 1 FROM Comment gc
                  WHERE gc.parent.id = c.id AND gc.isDeleted = false
              )
          )
    """)
    boolean hasVisibleDescendants(@Param("commentId") UUID commentId);

    long countByMarketPost_IdAndIsDeletedFalse(UUID marketPostId);

    @Query("SELECT c.marketPost.id, COUNT(c) FROM Comment c WHERE c.marketPost.id IN :postIds AND c.isDeleted = false GROUP BY c.marketPost.id")
    List<Object[]> countByMarketPostIdsAndIsDeletedFalse(@Param("postIds") List<UUID> postIds);
}
