package com.chosinhvien.backend.messaging.service.model;

import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import java.io.InputStream;

public record AttachmentDownload(
        ChatAttachmentResponse attachment,
        InputStream content
) {
}
