package com.chosinhvien.backend.messaging.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.Builder;

@Builder
public record ChatMessageSendRequest(
        @NotNull
        UUID conversationId,

        @NotBlank
        @Size(max = 8192)
        String content,

        // Giữ tương thích client cũ trong giai đoạn chuyển tiếp.
        @Size(max = 128)
        String clientMessageId,
        UUID attachmentId
) {
    public ChatMessageSendRequest(UUID conversationId, String content, String clientMessageId) {
        this(conversationId, content, clientMessageId, null);
    }
    @JsonIgnore
    @AssertTrue(message = "Nội dung không được vượt quá 8 KiB UTF-8")
    public boolean isContentWithinByteLimit() {
        return content == null ||
                content.getBytes(StandardCharsets.UTF_8).length
                        <= 8 * 1024;
    }
}
