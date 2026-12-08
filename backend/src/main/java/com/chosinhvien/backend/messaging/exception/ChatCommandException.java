package com.chosinhvien.backend.messaging.exception;

import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.dto.response.ChatCommandErrorResponse;
import lombok.Getter;

/**
 * Lỗi nghiệp vụ chat dùng chung BaseBusinessException của project. Không trả SQL
 * hay nội dung chat trong lỗi; chỉ trả mã lỗi và thông tin correlation cần thiết.
 */
@Getter
public final class ChatCommandException extends BaseBusinessException {
    private final ChatErrorCode commandCode;

    public ChatCommandException(ChatErrorCode code) { this(code, null); }

    public ChatCommandException(ChatErrorCode code, String clientMessageId) {
        super(code.getDomainErrorCode(), code.getDomainErrorCode().getDefaultMessage(),
                new ChatCommandErrorResponse(clientMessageId, code.name(), code == ChatErrorCode.DURABLE_UNAVAILABLE));
        this.commandCode = code;
    }
}
