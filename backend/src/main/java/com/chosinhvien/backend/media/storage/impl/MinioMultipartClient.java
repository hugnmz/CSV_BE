package com.chosinhvien.backend.media.storage.impl;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import io.minio.CreateMultipartUploadResponse;
import io.minio.ListPartsResponse;
import io.minio.MinioAsyncClient;
import io.minio.ObjectWriteResponse;
import io.minio.messages.Part;

import java.util.concurrent.CompletableFuture;

/**
 * Lớp bọc mỏng kế thừa MinioAsyncClient để mở quyền gọi các hàm S3 Multipart Upload
 * (create/list/complete/abort) vốn là protected trong MinIO Java SDK 8.5.x.
 */
final class MinioMultipartClient extends MinioAsyncClient {

    MinioMultipartClient(MinioAsyncClient delegate) {
        super(delegate);
    }

    // Khởi tạo phiên S3 Multipart Upload với Content-Type cố định
    CompletableFuture<CreateMultipartUploadResponse> createMultipart(
            String bucket, String region, String objectKey, String contentType) {
        try {
            Multimap<String, String> headers = HashMultimap.create();
            headers.put("Content-Type", contentType);
            return createMultipartUploadAsync(bucket, region, objectKey, headers, null);
        } catch (Exception ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }

    // Liệt kê tối đa 1000 part đã upload thành công trong phiên multipart
    CompletableFuture<ListPartsResponse> listUploadedParts(
            String bucket, String region, String objectKey, String uploadId) {
        try {
            return listPartsAsync(bucket, region, objectKey, 1000, 0, uploadId, null, null);
        } catch (Exception ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }

    // Gửi yêu cầu ghép danh sách part đã sắp xếp tăng dần thành object hoàn chỉnh
    CompletableFuture<ObjectWriteResponse> completeMultipart(
            String bucket, String region, String objectKey, String uploadId, Part[] parts) {
        try {
            return completeMultipartUploadAsync(bucket, region, objectKey, uploadId, parts, null, null);
        } catch (Exception ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }

    // Hủy phiên multipart đang dở trên S3/MinIO để giải phóng vùng lưu trữ tạm
    CompletableFuture<Void> abortMultipart(
            String bucket, String region, String objectKey, String uploadId) {
        try {
            return abortMultipartUploadAsync(bucket, region, objectKey, uploadId, null, null)
                    .thenApply(ignored -> null);
        } catch (Exception ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }
}
