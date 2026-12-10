package com.chosinhvien.backend.messaging.dto.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.util.List;

public record ChatIngestResponse(
        List<String> acceptedClientMessageIds,
        String status,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant acceptedAt
) {
}
