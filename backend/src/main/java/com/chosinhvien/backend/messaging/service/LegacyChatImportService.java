package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.request.LegacyChatImportRequest;

/**
 * Hợp đồng import record từ stream cũ. Chỉ khi method hoàn tất transaction thành công
 * thì worker mới được ACK/xóa record ở Redis.
 */
public interface LegacyChatImportService {
    void importMessage(LegacyChatImportRequest request);
}
