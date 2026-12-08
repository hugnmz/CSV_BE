package com.chosinhvien.backend.media.service;

import java.util.UUID;

/**
 * Hợp đồng điều phối xử lý trọn gói một MediaJob trên worker (snapshot -> kiểm dịch -> chuyển mã -> commit).
 */
public interface MediaJobProcessor {

    // Xử lý 1 job theo ID; tự quản lý lease heartbeat, dọn thư mục tạm và cập nhật trạng thái DB
    void process(UUID jobId);
}
