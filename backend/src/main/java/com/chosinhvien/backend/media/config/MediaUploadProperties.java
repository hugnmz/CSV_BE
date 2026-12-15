package com.chosinhvien.backend.media.config;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;

/** Tất cả giới hạn tập trung ở cấu hình; controller/worker không tự đặt một max-size khác. */
@Getter
@Setter
@ConfigurationProperties("app.media")
public class MediaUploadProperties {
    private boolean enabled;
    private boolean apiEnabled = true;
    private boolean workerEnabled;
    private String workerKind = "light";
    private long imageBytes = 10L * 1024 * 1024;
    private long videoBytes = 100L * 1024 * 1024;
    private long fileBytes = 20L * 1024 * 1024;
    private long dailyBytes = 1024L * 1024 * 1024;
    private int perMinute = 20;
    private int activeUploads = 5;
    private String quarantineBucket = "media-quarantine";
    private String publicBucket = "listing-images";
    // Khớp app.chat.attachments.bucket để download/P2P cũ vẫn đọc đúng original private.
    private String privateBucket = "chat-private";
    private String endpoint = "http://localhost:9000";
    private String publicEndpoint = "http://localhost:9000";
    private String accessKey;
    private String secretKey;
    // Signer có credential chỉ cho quarantine; internal client có quyền theo vai trò API hoặc
    // worker.
    private String signerAccessKey;
    private String signerSecretKey;
    private int processingBacklog = 10000;
    private String region = "us-east-1";
    private Duration sessionTtl = Duration.ofMinutes(10);
    private Duration credentialTtl = Duration.ofMinutes(10);
    private Duration leaseTtl = Duration.ofSeconds(60);
    private Duration videoTimeout = Duration.ofMinutes(15);
    private long imagePixels = 40_000_000;
    private int videoSeconds = 600;
    private long maxOutputBytes = 512L * 1024 * 1024;
    private Path temporaryDirectory = Path.of("/tmp/media-work");
    private String ffmpeg = "/usr/bin/ffmpeg";
    private String ffprobe = "/usr/bin/ffprobe";
    private String vipsThumbnailBin = "vipsthumbnail";
    private String vipsHeaderBin = "vipsheader";
    private int imageMaxConcurrency = 4;
    private Duration imageAcquireTimeout = Duration.ofSeconds(5);
    private Duration imageProcessTimeout = Duration.ofSeconds(10);
    private int imageDisplayQuality = 82;
    private int imageThumbnailQuality = 78;
    private int imageMaxEdgePx = 16384;
    private Duration presignedGetTtl = Duration.ofMinutes(10);
    private boolean lifecycleAutoConfigure = true;
    private String scannerHost = "clamav";
    private int scannerPort = 3310;
    private Duration scanTimeout = Duration.ofMinutes(3);
}