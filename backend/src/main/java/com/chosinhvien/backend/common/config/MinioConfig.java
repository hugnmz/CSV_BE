package com.chosinhvien.backend.common.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.SetBucketPolicyArgs;
import lombok.extern.slf4j.Slf4j;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import java.util.List;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.concurrent.TimeUnit;

@Configuration
@Slf4j
public class MinioConfig implements DisposableBean {
    // Keep each storage call below the attachment lease budget; never wait minutes
    // for a dead object store while a later worker acquires a replacement lease.
    private final OkHttpClient storageHttpClient = new OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .protocols(List.of(Protocol.HTTP_1_1))
            .connectionPool(new ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .addNetworkInterceptor(chain -> chain.proceed(
                    chain.request().newBuilder().header("Connection", "close").build()))
            .retryOnConnectionFailure(true)
            .build();

    @Value("${minio.endpoint}")
    private String endpoint;

    @Value("${minio.access-key}")
    private String accessKey;

    @Value("${minio.secret-key}")
    private String secretKey;

    @Value("${minio.bucket}")
    private String bucket;

    @Value("${minio.region:us-east-1}")
    private String region;

    // Tắt ở production (AWS S3): bucket + policy được tạo sẵn bằng hạ tầng, app không tự tạo.
    @Value("${minio.auto-create-bucket:true}")
    private boolean autoCreateBucket;

    @Bean
    public MinioClient minioClient() {
        MinioClient client = MinioClient.builder()
                .endpoint(endpoint)
                .region(region)
                .credentials(accessKey, secretKey)
                .httpClient(storageHttpClient)
                .build();

        if (!autoCreateBucket) {
            log.info("Storage: bỏ qua tự tạo bucket (minio.auto-create-bucket=false)");
            return client;
        }

        // Tự động tạo bucket nếu chưa tồn tại và set policy public-read
        try {
            boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
            if (!exists) {
                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                log.info("MinIO: Đã tạo bucket '{}'", bucket);

                // Policy public-read để frontend đọc ảnh trực tiếp không cần presigned URL
                String policy = """
                        {
                            "Version": "2012-10-17",
                            "Statement": [
                                {
                                    "Effect": "Allow",
                                    "Principal": {"AWS": ["*"]},
                                    "Action": ["s3:GetObject"],
                                    "Resource": ["arn:aws:s3:::%s/*"]
                                }
                            ]
                        }
                        """.formatted(bucket);
                client.setBucketPolicy(SetBucketPolicyArgs.builder()
                        .bucket(bucket)
                        .config(policy)
                        .build());
                log.info("MinIO: Đã set public-read policy cho bucket '{}'", bucket);
            } else {
                log.info("MinIO: Bucket '{}' đã tồn tại", bucket);
            }
        } catch (Exception e) {
            // Không throw để app vẫn start được khi MinIO chưa chạy (dev mode)
            log.warn("MinIO init warning (bucket check/create failed): {}", e.getMessage());
        }

        return client;
    }

    @Override
    public void destroy() {
        storageHttpClient.dispatcher().executorService().shutdown();
        storageHttpClient.connectionPool().evictAll();
    }
}
