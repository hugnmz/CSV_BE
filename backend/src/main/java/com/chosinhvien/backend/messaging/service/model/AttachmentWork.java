package com.chosinhvien.backend.messaging.service.model;

import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import java.util.UUID;

public record AttachmentWork(
        ChatAttachment attachment,
        UUID token
) {
}
