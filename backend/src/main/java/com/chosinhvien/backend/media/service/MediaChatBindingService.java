package com.chosinhvien.backend.media.service;

import java.util.UUID;

public interface MediaChatBindingService {

    UUID prepare(UUID owner, UUID conversation, UUID attachment);
    void attach(UUID uploadId, UUID messageId);
}
