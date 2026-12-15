package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.response.MediaStatusEvent;

import java.util.UUID;

/** Port đẩy trạng thái xử lý media về người dùng (DIP — tách khỏi STOMP). */
public interface MediaStatusNotifier {

    void notifyAfterCommit(UUID ownerId, MediaStatusEvent event);
}
