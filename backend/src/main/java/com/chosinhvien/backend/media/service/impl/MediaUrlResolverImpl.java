package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.service.MediaUrlResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Triển khai chuyển đổi objectKey sang URL public theo cấu hình minio.public-url và bucket.
 */
@Component
public class MediaUrlResolverImpl implements MediaUrlResolver {

    @Value("${minio.public-url:${minio.endpoint:http://localhost:9000}}")
    private String publicUrl;

    @Value("${minio.bucket:listing-images}")
    private String bucket;

    @Override
    public String resolveUrl(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return null;
        }
        // Chuẩn hóa dấu gạch chéo ở đầu/cuối để ghép URL hợp lệ
        String base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        String key = objectKey.startsWith("/") ? objectKey.substring(1) : objectKey;
        return String.format("%s/%s/%s", base, bucket, key);
    }
}
