package com.chosinhvien.backend.listing.entity;

import com.chosinhvien.backend.media.entity.MediaAsset;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "market_post_media")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketPostMedia {

    @EmbeddedId
    private MarketPostMediaId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("marketPostId")
    @JoinColumn(name = "market_post_id", nullable = false)
    private MarketPost marketPost;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("mediaAssetId")
    @JoinColumn(name = "media_asset_id", nullable = false)
    private MediaAsset mediaAsset;

    @Builder.Default
    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;
}
