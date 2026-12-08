package com.chosinhvien.backend.messaging.dto.request;

import java.util.UUID;
import jakarta.validation.constraints.NotNull;

/** Mở hội thoại cá nhân với một người; tài khoản hiện tại lấy từ Principal. */
public record CreateConversationRequest(
        @NotNull UUID partnerId) {
}
