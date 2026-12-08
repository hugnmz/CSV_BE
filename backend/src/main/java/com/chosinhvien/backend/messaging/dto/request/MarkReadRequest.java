package com.chosinhvien.backend.messaging.dto.request;

import java.util.UUID;

public record MarkReadRequest(
        UUID messageId
) {
}
