package com.chosinhvien.backend.messaging.common;

import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class ChatMessageValidator {
    public static final long MAX_SAFE_SEQUENCE = 9_007_199_254_740_991L;
    public static final int MAX_TEXT_BYTES = 8 * 1024;

    private ChatMessageValidator() {}

    public static UUID clientId(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
            return id;
        } catch (RuntimeException ex) {
            throw new ChatCommandException(ChatErrorCode.INVALID_CLIENT_MESSAGE_ID);
        }
    }

    public static String normalize(String value) {
        if (value == null || value.isBlank() || value.getBytes(StandardCharsets.UTF_8).length > MAX_TEXT_BYTES) {
            throw new ChatCommandException(ChatErrorCode.INVALID_CONTENT);
        }
        return value.trim();
    }
}
