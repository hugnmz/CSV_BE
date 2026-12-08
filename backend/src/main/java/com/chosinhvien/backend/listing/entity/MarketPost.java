package com.chosinhvien.backend.listing.entity;

import com.chosinhvien.backend.auth.entity.School;
import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.common.entity.BaseEntity;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "market_posts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketPost extends BaseEntity {

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Builder.Default
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(nullable = false, length = 20)
    private MarketPostStatus status = MarketPostStatus.ACTIVE;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    private User seller;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "school_id", nullable = false)
    private School school;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id")
    private Location location;

    @Builder.Default
    @Column(name = "view_count", nullable = false)
    private Long viewCount = 0L;

    @Version
    @Builder.Default
    @Column(nullable = false)
    private Long version = 0L;

    private Instant hiddenAt;

    @Enumerated(EnumType.STRING)
    private MarketPostStatus hiddenFromStatus;

    @OneToOne(mappedBy = "marketPost", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private TextbookMarketPostDetail textbookDetail;

    @Builder.Default
    @OneToMany(mappedBy = "marketPost", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private Set<MarketPostMedia> mediaList = new HashSet<>();
}
