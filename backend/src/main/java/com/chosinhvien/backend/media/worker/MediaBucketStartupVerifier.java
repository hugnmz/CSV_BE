package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Xác minh bucket quarantine và bucket private tồn tại và KHÔNG mở public read ngay khi ứng dụng khởi động.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaBucketStartupVerifier implements ApplicationRunner {

    private final UploadObjectStorage storage;

    @Override
    public void run(ApplicationArguments args) {
        storage.ensureBuckets();
    }
}
