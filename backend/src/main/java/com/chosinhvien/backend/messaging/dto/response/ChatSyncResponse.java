package com.chosinhvien.backend.messaging.dto.response;

import java.util.List;

/**
 * Một trang tin bù theo sequence tăng dần. Client chỉ lưu nextSequence làm cursor
 * sau khi đã lưu thành công toàn bộ messages của trang.
 */
public record ChatSyncResponse(List<ChatMessageResponse> messages, long nextSequence, boolean hasMore) {}
