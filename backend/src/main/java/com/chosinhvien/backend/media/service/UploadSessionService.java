package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.response.UploadSessionResponse;

import java.util.UUID;

/**
 * Quản lý vòng đời phiên soạn thảo (upload session) cho bài đăng và cuộc trò chuyện chat.
 */
public interface UploadSessionService {

    // Tạo phiên upload mới cho form đăng/sửa bài đăng
    UploadSessionResponse createListingSession(UUID ownerId);

    // Tạo phiên upload mới cho một cuộc trò chuyện chat (có kiểm tra quyền CHAT_SEND và thành viên)
    UploadSessionResponse createChatSession(UUID ownerId, UUID conversationId);

    // Gia hạn thời gian sống của phiên khi tab soạn thảo còn mở
    void heartbeat(UUID ownerId, UUID sessionId);

    // Đóng phiên và đánh dấu hủy toàn bộ media chưa binding (lũy đẳng)
    void cancel(UUID ownerId, UUID sessionId);
}
