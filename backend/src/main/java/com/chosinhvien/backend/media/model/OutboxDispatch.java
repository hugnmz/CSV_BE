package com.chosinhvien.backend.media.model;

import com.chosinhvien.backend.media.dto.response.MediaJobPayload;
import java.util.UUID;

public record OutboxDispatch(
        UUID outboxId,
        UUID jobId,
        UUID leaseToken,
        String routingKey,
        MediaJobPayload payload
) {
}
