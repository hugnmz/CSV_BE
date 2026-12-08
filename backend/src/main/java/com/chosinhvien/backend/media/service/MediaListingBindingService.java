package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.listing.entity.MarketPost;

import java.util.List;
import java.util.UUID;

public interface MediaListingBindingService {

    void replace(MarketPost post, UUID owner, List<UUID> requested);
    void releaseAll(MarketPost post);

}
