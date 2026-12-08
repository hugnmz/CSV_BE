package com.chosinhvien.backend.common.exception;

import lombok.Getter;

@Getter
public class UnauthorizedException extends BaseBusinessException {

    public UnauthorizedException(String message) {
        super(ErrorCode.UNAUTHENTICATED, message);
    }

    public UnauthorizedException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
