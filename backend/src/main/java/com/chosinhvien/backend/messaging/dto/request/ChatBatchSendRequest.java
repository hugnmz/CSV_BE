package com.chosinhvien.backend.messaging.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ChatBatchSendRequest(
        @NotEmpty @Size(max = 20) List<@Valid ChatMessageSendRequest> messages
) {
}
