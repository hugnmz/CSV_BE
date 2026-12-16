package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.response.PresignedDownloadUrlResponse;
import com.chosinhvien.backend.media.dto.response.ReferenceResponse;

import java.util.UUID;

public interface ListingFileDeliveryService {
    ReferenceResponse authorize(UUID postId, UUID assetId);
    PresignedDownloadUrlResponse presignDownload(ReferenceResponse referenceResponse);
}
