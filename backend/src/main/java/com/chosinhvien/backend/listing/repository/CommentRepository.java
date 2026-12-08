package com.chosinhvien.backend.listing.repository;

import com.chosinhvien.backend.listing.entity.Comment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface CommentRepository extends JpaRepository<Comment, UUID> {

    Page<Comment> findByMarketPost_IdAndIsDeletedFalseOrderByCreatedAtDesc(UUID marketPostId, Pageable pageable);

    long countByMarketPost_IdAndIsDeletedFalse(UUID marketPostId);

    @Query("SELECT c.marketPost.id, COUNT(c) FROM Comment c WHERE c.marketPost.id IN :postIds AND c.isDeleted = false GROUP BY c.marketPost.id")
    List<Object[]> countByMarketPostIdsAndIsDeletedFalse(@Param("postIds") List<UUID> postIds);
}
