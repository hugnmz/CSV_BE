package com.chosinhvien.backend.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Lớp ngoại lệ cơ sở cho toàn bộ các ngoại lệ nghiệp vụ trong ứng dụng (Base Business Exception).
 * Tối ưu hiệu năng cao (Zero-cost stack trace) cho các lỗi 4xx bằng cách vô hiệu hóa fillInStackTrace.
 */
@Getter
public class BaseBusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Object details;

    public BaseBusinessException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage(), null, false, false);
        this.errorCode = errorCode;
        this.details = null;
    }

    public BaseBusinessException(ErrorCode errorCode, String customMessage) {
        super(customMessage != null ? customMessage : errorCode.getDefaultMessage(), null, false, false);
        this.errorCode = errorCode;
        this.details = null;
    }

    public BaseBusinessException(ErrorCode errorCode, String customMessage, Object details) {
        super(customMessage != null ? customMessage : errorCode.getDefaultMessage(), null, false, false);
        this.errorCode = errorCode;
        this.details = details;
    }

    public BaseBusinessException(ErrorCode errorCode, Object details) {
        super(errorCode.getDefaultMessage(), null, false, false);
        this.errorCode = errorCode;
        this.details = details;
    }

    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }

    public HttpStatus getHttpStatus() {
        return errorCode.getHttpStatus();
    }

    public int getStatusCode() {
        return errorCode.getHttpStatus().value();
    }
}
