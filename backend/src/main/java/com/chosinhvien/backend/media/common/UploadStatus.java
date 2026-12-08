package com.chosinhvien.backend.media.common;

/** Giá trị domain dùng thống nhất giữa DB, API và worker. */
public enum UploadStatus {
    PENDING_UPLOAD,
    PROCESSING,
    READY,
    REJECTED,
    FAILED,
    CANCELLED,
    EXPIRED,
    DELETING,
    DELETED
}