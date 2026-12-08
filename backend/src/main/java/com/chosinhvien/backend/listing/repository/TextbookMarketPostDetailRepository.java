package com.chosinhvien.backend.listing.repository;

import com.chosinhvien.backend.listing.entity.TextbookMarketPostDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface TextbookMarketPostDetailRepository extends JpaRepository<TextbookMarketPostDetail, UUID> {
    Optional<TextbookMarketPostDetail> findByCourseCode(String courseCode);
}
