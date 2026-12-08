package com.chosinhvien.backend.listing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarketPostMediaId implements Serializable {

    @Column(name = "market_post_id")
    private UUID marketPostId;

    @Column(name = "media_asset_id")
    private UUID mediaAssetId;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        MarketPostMediaId that = (MarketPostMediaId) o;
        return Objects.equals(marketPostId, that.marketPostId) &&
                Objects.equals(mediaAssetId, that.mediaAssetId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(marketPostId, mediaAssetId);
    }
}
