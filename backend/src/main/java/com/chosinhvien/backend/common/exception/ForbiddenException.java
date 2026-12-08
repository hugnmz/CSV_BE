package com.chosinhvien.backend.common.exception;

import lombok.Getter;

@Getter
public class ForbiddenException extends BaseBusinessException {

    public ForbiddenException(String message) {
        super(ErrorCode.ACCESS_DENIED, message);
    }

    public ForbiddenException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
