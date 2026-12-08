package com.chosinhvien.backend.media.dto.response;

import java.util.UUID;

/**
 * Payload gọn nhẹ gửi qua RabbitMQ: chỉ chứa định danh công việc và checksum nguồn,
 * tuyệt đối không đưa byte file hay URL ký vào hàng đợi.
 */
public record MediaJobPayload(
        UUID jobId,
        UUID uploadId,
        String sourceVersion,
        String sourceSha256,
        int pipelineVersion) {}
