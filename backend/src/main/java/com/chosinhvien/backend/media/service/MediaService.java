package com.chosinhvien.backend.media.service;


import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.dto.request.CreateMediaUploadRequest;
import com.chosinhvien.backend.media.dto.response.CreateMediaUploadResponse;
import com.chosinhvien.backend.media.dto.response.MediaAssetResponse;

import java.util.UUID;

public interface MediaService {
    CreateMediaUploadResponse createUpload(CreateMediaUploadRequest request, UUID currentUserId);

    MediaAssetResponse confirmUpdate(UUID mediaId, UserPrincipal user);
}
