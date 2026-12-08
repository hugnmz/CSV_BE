package com.chosinhvien.backend.common.exception;

import lombok.Getter;
import java.util.Map;

@Getter
public class InputValidationException extends BaseBusinessException {

    private final String field;

    public InputValidationException(String field, String message) {
        super(ErrorCode.VALIDATION_FAILED, message, Map.of(field, message));
        this.field = field;
    }
}
