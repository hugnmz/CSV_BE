package com.chosinhvien.backend.listing.document;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.*;

import java.math.BigDecimal;
import java.time.Instant;

@Document(indexName = "market_posts")
@Setting(settingPath = "elasticsearch/market-posts-settings.json")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MarketPostDocument {

    @Id
    private String id; // UUID dưới dạng String

    @Field(type = FieldType.Text, analyzer = "vi_analyzer", searchAnalyzer = "vi_analyzer")
    private String title;

    @Field(type = FieldType.Text, analyzer = "vi_analyzer", searchAnalyzer = "vi_analyzer")
    private String description;

    @Field(type = FieldType.Keyword)
    private String status; // "ACTIVE", "SOLD", "HIDDEN", "DELETED"

    @Field(type = FieldType.Double)
    private BigDecimal price;

    // ── Category ──
    @Field(type = FieldType.Keyword)
    private String categoryId;

    @Field(type = FieldType.Keyword)
    private String categoryName;

    @Field(type = FieldType.Boolean)
    private Boolean isTextbook;

    @Field(type = FieldType.Keyword)
    private String courseCode;

    // ── School / Location ──
    @Field(type = FieldType.Keyword)
    private String schoolId;

    @Field(type = FieldType.Keyword)
    private String schoolName;   // Thêm để map đủ MarketPostSummaryResponse.schoolName

    @Field(type = FieldType.Keyword)
    private String locationId;

    // ── Seller ──
    @Field(type = FieldType.Keyword)
    private String sellerId;

    @Field(type = FieldType.Text)
    private String sellerName;

    @Field(type = FieldType.Keyword)
    private String sellerAvatarUrl;   // Thêm để map đủ MarketPostSummaryResponse.sellerAvatarUrl

    @Field(type = FieldType.Double)
    private Double sellerReputationScore; // Thêm để map đủ MarketPostSummaryResponse.sellerReputationScore

    // ── Media ──
    @Field(type = FieldType.Keyword)
    private String thumbnailUrl;

    // ── Metrics ──
    @Field(type = FieldType.Long)
    private Long viewCount;

    @Field(type = FieldType.Long)
    private Long commentCount;

    // ── Timestamps ──
    @Field(type = FieldType.Date, format = DateFormat.date_time)
    private Instant createdAt;

    @Field(type = FieldType.Date, format = DateFormat.date_time)
    private Instant updatedAt;
}
