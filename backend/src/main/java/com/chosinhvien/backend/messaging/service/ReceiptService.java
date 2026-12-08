package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.request.ReceiptCommand;
import com.chosinhvien.backend.messaging.dto.response.ReceiptSnapshot;
import java.util.UUID;

/**
 * Hợp đồng xác nhận nhận/đọc. accountId là người thực hiện lấy từ Principal;
 * không cho client chọn account khác để xác nhận thay.
 */
public interface ReceiptService {
    ReceiptSnapshot acknowledge(UUID accountId, ReceiptCommand command);
}
