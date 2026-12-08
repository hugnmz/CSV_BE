package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.response.DownloadResponse;
import com.chosinhvien.backend.media.dto.response.ReferenceResponse;

import java.util.UUID;

public interface ListingFileDeliveryService {
    ReferenceResponse authorize(UUID postId, UUID assetId);
    DownloadResponse open(ReferenceResponse referenceResponse);
}
