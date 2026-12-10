package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentStartupValidator implements ApplicationRunner {
    private final ChatAttachmentProperties properties;
    private final ChatAttachmentStorage storage;
    private final String listingBucket;

    public ChatAttachmentStartupValidator(
            ChatAttachmentProperties properties,
            ChatAttachmentStorage storage,
            @Value("${minio.bucket}") String listingBucket
    ) {
        this.properties = properties;
        this.storage = storage;
        this.listingBucket = listingBucket;
    }

    @Override
    public void run(ApplicationArguments arguments) throws Exception {
        if (properties.getBucket().equals(listingBucket)
                || !properties.getBucket().matches("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]")
                || properties.getScannerHost() == null
                || properties.getScannerHost().isBlank()
                || properties.getScannerPort() < 1
                || properties.getScannerPort() > 65535
                || properties.getScanTimeoutSeconds() < 1
                || properties.getScanTimeoutSeconds() > 60
                || properties.getDailyBytes() < 10485760
                || properties.getDailyBytes() > 1073741824
                || properties.getDailyFiles() < 1
                || properties.getDailyFiles() > 1000) {
            throw new IllegalStateException("Invalid private chat attachment configuration");
        }
        storage.ensurePrivate();
    }
}
