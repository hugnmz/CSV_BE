package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Xác minh bucket quarantine/private tồn tại, KHÔNG mở public read,
 * và tự động áp dụng S3/MinIO Lifecycle 1 ngày khi khởi động.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaBucketStartupVerifier implements ApplicationRunner {

    private final UploadObjectStorage storage;
    private final MediaUploadProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        storage.ensureBuckets();
        if (properties.isLifecycleAutoConfigure()) {
            storage.ensureLifecycleRules();
        }
    }
}
