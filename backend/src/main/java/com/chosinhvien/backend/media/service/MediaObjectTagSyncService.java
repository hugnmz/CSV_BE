package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.entity.MediaObject;

import java.util.Collection;

/**
 * Đồng bộ trạng thái tag S3/MinIO (xóa tag status=temp khi bind, gắn lại status=temp khi gỡ/xóa)
 * chạy song song bằng Virtual Threads sau khi transaction DB commit (afterCommit).
 */
public interface MediaObjectTagSyncService {

    /** Lên lịch xóa tag status=temp cho các object đã được gắn bền vững sau khi DB commit. */
    void clearTempTagsAfterCommit(Collection<MediaObject> objects);

    /** Lên lịch gắn lại tag status=temp cho các object bị gỡ bỏ để S3 Lifecycle tự xóa sau 24h. */
    void markTempTagsAfterCommit(Collection<MediaObject> objects);
}
