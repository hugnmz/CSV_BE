package com.chosinhvien.backend.listing.mapper;

import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.listing.document.MarketPostDocument;
import com.chosinhvien.backend.listing.dto.request.TextbookDetailDto;
import com.chosinhvien.backend.listing.dto.response.*;
import com.chosinhvien.backend.listing.entity.*;
import com.chosinhvien.backend.media.common.MediaAssetType;
import com.chosinhvien.backend.media.dto.response.MediaAssetResponse;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.service.MediaUrlResolver;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Mapper(componentModel = "spring")
public abstract class ListingMapper {

    @Autowired
    protected MediaUrlResolver mediaUrlResolver;

    // ─────────────────────────────────────────────────────────────
    // MarketPost Entity → MarketPostDetailResponse (UC-09,11,12,13,14)
    // ─────────────────────────────────────────────────────────────

    @Mapping(target = "seller", source = "seller")
    @Mapping(target = "category", source = "category")
    @Mapping(target = "location", source = "location")
    @Mapping(target = "textbookDetail", source = "textbookDetail")
    @Mapping(target = "mediaAssets", source = "mediaList", qualifiedByName = "mediaSetToList")
    @Mapping(target = "viewCount", source = "viewCount")
    public abstract MarketPostDetailResponse toDetailResponse(MarketPost marketPost);

    // ─────────────────────────────────────────────────────────────
    // MarketPost Entity → MarketPostSummaryResponse (UC-10)
    // Dùng cho getSellerListings() - load từ JPA
    // ─────────────────────────────────────────────────────────────

    @Mapping(target = "sellerId", source = "seller.id")
    @Mapping(target = "sellerName", source = "seller.fullName")
    @Mapping(target = "sellerAvatarUrl", source = "seller.avatarUrl")
    @Mapping(target = "sellerReputationScore", source = "seller.reputationScore")
    @Mapping(target = "schoolName", source = "school.name")
    @Mapping(target = "categoryName", source = "category.name")
    @Mapping(target = "isTextbook", source = "category.isTextbook")
    @Mapping(target = "courseCode", source = "textbookDetail.courseCode")
    @Mapping(target = "thumbnailUrl", source = "mediaList", qualifiedByName = "extractThumbnail")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "commentCount", ignore = true)
    public abstract MarketPostSummaryResponse toSummaryResponse(MarketPost marketPost);

    public abstract List<MarketPostSummaryResponse> toSummaryResponseList(List<MarketPost> posts);

    // ─────────────────────────────────────────────────────────────
    // MarketPostDocument (ES) → MarketPostSummaryResponse (UC-15,16)
    // Dùng cho searchAndFilterListings() - load từ Elasticsearch
    // ─────────────────────────────────────────────────────────────

    @Mapping(target = "id", source = "id", qualifiedByName = "stringToUuid")
    @Mapping(target = "status", expression = "java(com.chosinhvien.backend.listing.common.MarketPostStatus.valueOf(document.getStatus()))")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "commentCount", source = "commentCount")
    public abstract MarketPostSummaryResponse toSummaryFromDocument(MarketPostDocument document);

    public abstract List<MarketPostSummaryResponse> toSummaryFromDocumentList(List<MarketPostDocument> documents);

    // ─────────────────────────────────────────────────────────────
    // Sub-entity Mappers
    // ─────────────────────────────────────────────────────────────

    @Mapping(target = "fullName", source = "fullName")
    @Mapping(target = "avatarUrl", source = "avatarUrl")
    @Mapping(target = "reputationScore", source = "reputationScore")
    @Mapping(target = "verifiedStudent", source = "verifiedStudent")
    public abstract SellerSummaryResponse toSellerSummary(User user);

    @Mapping(target = "name", source = "name")
    @Mapping(target = "code", source = "code")
    @Mapping(target = "isTextbook", source = "isTextbook")
    @Mapping(target = "iconUrl", source = "iconUrl")
    @Mapping(target = "parentId", source = "parent.id")
    public abstract CategoryResponse toCategoryResponse(Category category);

    @Mapping(target = "name", source = "name")
    @Mapping(target = "address", source = "address")
    @Mapping(target = "schoolId", source = "school.id")
    public abstract LocationResponse toLocationResponse(Location location);

    @Mapping(target = "courseCode", source = "courseCode")
    @Mapping(target = "lecturerName", source = "lecturerName")
    @Mapping(target = "edition", source = "edition")
    public abstract TextbookDetailDto toTextbookDetailDto(TextbookMarketPostDetail detail);

    // ─────────────────────────────────────────────────────────────
    // Custom helper methods
    // ─────────────────────────────────────────────────────────────

    @Named("extractThumbnail")
    public String extractThumbnail(Set<MarketPostMedia> mediaList) {
        if (mediaList == null || mediaList.isEmpty()) return null;
        return mediaList.stream()
                .min((a, b) -> Integer.compare(a.getSortOrder(), b.getSortOrder()))
                .map(m -> {
                    MediaAsset asset = m.getMediaAsset();
                    String key = asset.getThumbnailObjectKey() != null ? asset.getThumbnailObjectKey() : asset.getObjectKey();
                    return mediaUrlResolver.resolveUrl(key);
                })
                .orElse(null);
    }

    @Named("mediaSetToList")
    public List<MediaAssetResponse> mediaSetToList(Set<MarketPostMedia> mediaList) {
        if (mediaList == null) return List.of();
        return mediaList.stream()
                .sorted((a, b) -> Integer.compare(a.getSortOrder(), b.getSortOrder()))
                .map(m -> {
                    MediaAsset asset = m.getMediaAsset();
                    return MediaAssetResponse.builder()
                            .id(asset.getId())
                            .url(mediaUrlResolver.resolveUrl(asset.getObjectKey()))
                            .thumbnailUrl(mediaUrlResolver.resolveUrl(
                                    asset.getThumbnailObjectKey() != null ? asset.getThumbnailObjectKey() : asset.getObjectKey()
                            ))
                            .mediaType(asset.getMediaType())
                            .mimeType(asset.getMediaType().toString())
                            .fileSize(asset.getFileSize())
                            .width(asset.getWidth())
                            .height(asset.getHeight())
                            .durationMs(asset.getDurationMs())
                            .status(asset.getStatus())
                            .sortOrder(m.getSortOrder())
                            .createdAt(asset.getCreatedAt())
                            .build();
                })
                .toList();
    }

    @Named("stringToUuid")
    public UUID stringToUuid(String id) {
        return id != null ? UUID.fromString(id) : null;
    }

    @Mapping(target = "marketPostId", source = "marketPost.id")
    @Mapping(target = "parentId", source = "parent.id")
    @Mapping(target = "depth", expression = "java(savedComment.getDepth() != null ? savedComment.getDepth() : (short) 0)")
    @Mapping(target = "replyToCommentId", source = "replyToComment.id")
    @Mapping(target = "replyToAuthor", source = "replyToAuthor")
    @Mapping(target = "content", expression = "java(Boolean.TRUE.equals(savedComment.getIsDeleted()) ? null : savedComment.getContent())")
    @Mapping(target = "replyCount", ignore = true)
    public abstract CommentResponse toCommentResponse(Comment savedComment);
}
