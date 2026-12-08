package com.chosinhvien.backend.messaging.common;

import com.chosinhvien.backend.common.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ChatErrorCode {
    FORBIDDEN(ErrorCode.ACCESS_DENIED),
    IDEMPOTENCY_CONFLICT(ErrorCode.CHAT_IDEMPOTENCY_CONFLICT),
    INVALID_CLIENT_MESSAGE_ID(ErrorCode.CHAT_INVALID_COMMAND),
    INVALID_CONTENT(ErrorCode.CHAT_INVALID_COMMAND),
    INVALID_CURSOR(ErrorCode.CHAT_INVALID_COMMAND),
    INVALID_MESSAGE_IDS(ErrorCode.CHAT_INVALID_COMMAND),
    SEQUENCE_EXHAUSTED(ErrorCode.CHAT_SEQUENCE_EXHAUSTED),
    DURABLE_UNAVAILABLE(ErrorCode.CHAT_DURABLE_UNAVAILABLE);

    private final ErrorCode domainErrorCode;
}
