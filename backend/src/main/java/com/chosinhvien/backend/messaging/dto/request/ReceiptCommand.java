package com.chosinhvien.backend.messaging.dto.request;

import com.chosinhvien.backend.messaging.common.ReceiptType;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Yêu cầu xác nhận theo messageId. Account xác nhận lấy từ Principal ở controller,
 * không cho client truyền recipientId để xác nhận thay người khác.
 */
public record ReceiptCommand(@NotNull UUID messageId, @NotNull ReceiptType type) {}
