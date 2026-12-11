package com.chosinhvien.backend.media.service;

import java.util.UUID;

/**
 * Gắn MediaAsset đã kiểm dịch (READY) làm ảnh đại diện cho người dùng
 * và giải phóng ảnh đại diện cũ để worker dọn dẹp khỏi MinIO.
 */
public interface MediaAvatarBindingService {

    /**
     * Gắn mediaAssetId làm avatar của userId.
     *
     * @return URL công khai của ảnh đại diện mới
     */
    String bindAvatar(UUID userId, UUID mediaAssetId);
}
