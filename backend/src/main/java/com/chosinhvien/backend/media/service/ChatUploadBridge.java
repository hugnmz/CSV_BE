package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;

/**
 * Cầu nối nghiệp vụ giữa MediaUpload (pipeline mới) và ChatAttachment (module chat).
 */
public interface ChatUploadBridge {

    // Đặt chỗ ChatAttachment ngay khi khởi tạo upload cho mục đích CHAT
    void reserve(MediaUpload mediaUpload, UploadSession uploadSession, InitMediaUploadRequest request);

    // Chuyển ChatAttachment sang AVAILABLE sau khi worker kiểm dịch xong bản gốc
    void ready(MediaUpload upload, MediaObject original);

    // Đánh dấu ChatAttachment không khả dụng (CANCELLED/REJECTED) khi user hủy hoặc file vi phạm
    void unavailable(MediaUpload upload, boolean cancelled);
}
