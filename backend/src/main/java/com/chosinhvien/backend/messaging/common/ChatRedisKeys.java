package com.chosinhvien.backend.messaging.common;

public final class ChatRedisKeys {
    public static final String MESSAGE_STREAM = "chat:stream:messages";
    public static final String SEQUENCE_PREFIX = "chat:seq:";

    private ChatRedisKeys() {}
}
