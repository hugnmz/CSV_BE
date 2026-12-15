package com.chosinhvien.backend.media.exception;

import com.chosinhvien.backend.common.exception.*;

import java.util.Map;

/**
 * Dùng chung envelope/handler hiện có, reason ổn định cho frontend; không trả stack trace/storage
 * key.
 */
public final class MediaException extends BaseBusinessException {

    private final String reason;

    public MediaException(ErrorCode code, String reason) {
        super(code, code.getDefaultMessage(), Map.of("reason", reason));
        this.reason = reason;
    }

    public String getReason() {
        return reason;
    }

    public static MediaException invalid(String reason) {
        return new MediaException(ErrorCode.MEDIA_INVALID, reason);
    }

    public static MediaException conflict(String reason) {
        return new MediaException(ErrorCode.MEDIA_CONFLICT, reason);
    }

    public static MediaException rejected(String reason) {
        return new MediaException(ErrorCode.MEDIA_REJECTED, reason);
    }

    public static MediaException unavailable() {
        return new MediaException(ErrorCode.MEDIA_UNAVAILABLE, "STORAGE_UNAVAILABLE");
    }

    public static MediaException quota(String reason) {
        return new MediaException(ErrorCode.MEDIA_QUOTA, reason);
    }
}