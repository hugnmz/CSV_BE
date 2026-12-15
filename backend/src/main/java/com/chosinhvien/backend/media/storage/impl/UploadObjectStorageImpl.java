package com.chosinhvien.backend.media.storage.impl;

import com.chosinhvien.backend.media.common.TransferMode;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.request.MultipartPartRequest;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.dto.response.PartUrlResponse;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;
import com.chosinhvien.backend.media.dto.response.UploadedPart;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import io.minio.*;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;
import io.minio.messages.*;
import lombok.extern.slf4j.Slf4j;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ContentDisposition;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

/**
 * Triển khai lưu trữ MinIO/S3 cho pipeline media:
 * - Bật HTTP Keep-Alive (ConnectionPool) và dùng UploadObjectArgs (file-backed) để tái sử dụng kết nối an toàn.
 * - Hỗ trợ Object Tagging (status=temp), Range GET 8 KB, Server-Side Copy, Presigned GET URL và Lifecycle 1 ngày.
 */
@Component
@Slf4j
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class UploadObjectStorageImpl implements UploadObjectStorage, DisposableBean {

    public static final long MULTIPART_CHUNK_BYTES = 5L * 1024 * 1024;
    public static final int MAX_MULTIPART_COUNT = 20;

    private final MediaUploadProperties properties;
    private final OkHttpClient httpClient;
    private final MinioClient internalClient;
    private final MinioClient signerClient;
    private final MinioMultipartClient multipartClient;

    public UploadObjectStorageImpl(MediaUploadProperties properties) {
        this.properties = properties;

        // AWS S3 đóng socket keep-alive rảnh rất nhanh (~5-10s), nên giữ idle tối đa 4s + HTTP/1.1
        // kết hợp retry repeatable từ Path trong writeWithTags để vừa nhanh vừa không bị EOFException/Broken pipe.
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .callTimeout(120, TimeUnit.SECONDS)
                .protocols(List.of(Protocol.HTTP_1_1))
                .connectionPool(new ConnectionPool(5, 4, TimeUnit.SECONDS))
                .retryOnConnectionFailure(true)
                .build();

        this.internalClient = MinioClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .region(properties.getRegion())
                .httpClient(httpClient)
                .build();

        MinioAsyncClient asyncClient = MinioAsyncClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .region(properties.getRegion())
                .httpClient(httpClient)
                .build();
        this.multipartClient = new MinioMultipartClient(asyncClient);

        String signerKey = StringUtils.hasText(properties.getSignerAccessKey())
                ? properties.getSignerAccessKey()
                : properties.getAccessKey();
        String signerSecret = StringUtils.hasText(properties.getSignerSecretKey())
                ? properties.getSignerSecretKey()
                : properties.getSecretKey();
        String publicEndpoint = StringUtils.hasText(properties.getPublicEndpoint())
                ? properties.getPublicEndpoint()
                : properties.getEndpoint();

        this.signerClient = MinioClient.builder()
                .endpoint(publicEndpoint)
                .credentials(signerKey, signerSecret)
                .region(properties.getRegion())
                .httpClient(httpClient)
                .build();
    }

    @Override
    public String initiateMultipart(MediaUpload upload) {
        try {
            CreateMultipartUploadResponse response = multipartClient
                    .createMultipart(
                            upload.getSourceBucket(),
                            properties.getRegion(),
                            upload.getSourceKey(),
                            upload.getDeclaredType())
                    .join();
            return response.result().uploadId();
        } catch (Exception ex) {
            log.warn("Không thể khởi tạo multipart upload cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public UploadCredentialsResponse credentials(MediaUpload upload, Instant expiresAt) {
        if (upload.getMode() == TransferMode.MULTIPART) {
            int totalParts = (int) Math.max(1, (upload.getSourceSize() + MULTIPART_CHUNK_BYTES - 1) / MULTIPART_CHUNK_BYTES);
            return new UploadCredentialsResponse(
                    upload.getId(),
                    TransferMode.MULTIPART,
                    null,
                    "PUT",
                    Map.of(),
                    MULTIPART_CHUNK_BYTES,
                    Math.min(totalParts, MAX_MULTIPART_COUNT),
                    expiresAt);
        }

        try {
            ZonedDateTime expiry = ZonedDateTime.ofInstant(expiresAt, ZoneOffset.UTC);
            PostPolicy policy = new PostPolicy(upload.getSourceBucket(), expiry);
            policy.addEqualsCondition("key", upload.getSourceKey());
            policy.addEqualsCondition("Content-Type", upload.getDeclaredType());
            policy.addContentLengthRangeCondition(upload.getSourceSize(), upload.getSourceSize());

            Map<String, String> formData = new LinkedHashMap<>(signerClient.getPresignedPostFormData(policy));
            formData.put("key", upload.getSourceKey());
            formData.put("Content-Type", upload.getDeclaredType());

            String base = properties.getPublicEndpoint().replaceAll("/+$", "");
            String postUrl = base + "/" + upload.getSourceBucket();

            return new UploadCredentialsResponse(
                    upload.getId(),
                    TransferMode.POST,
                    postUrl,
                    "POST",
                    Collections.unmodifiableMap(formData),
                    upload.getSourceSize(),
                    1,
                    expiresAt);
        } catch (Exception ex) {
            log.warn("Không thể ký POST policy cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public List<PartUrlResponse> partUrls(MediaUpload upload, List<Integer> partNumbers, Instant expiresAt) {
        if (!StringUtils.hasText(upload.getMultipartId())) {
            throw MediaException.conflict("MULTIPART_NOT_INITIALIZED");
        }
        int expirySeconds = (int) Math.max(60, Duration.between(Instant.now(), expiresAt).toSeconds());
        List<PartUrlResponse> result = new ArrayList<>(partNumbers.size());

        try {
            for (Integer partNumber : partNumbers) {
                Map<String, String> queryParams = Map.of(
                        "uploadId", upload.getMultipartId(),
                        "partNumber", String.valueOf(partNumber));

                String signedUrl = signerClient.getPresignedObjectUrl(
                        GetPresignedObjectUrlArgs.builder()
                                .method(Method.PUT)
                                .bucket(upload.getSourceBucket())
                                .object(upload.getSourceKey())
                                .expiry(expirySeconds, TimeUnit.SECONDS)
                                .extraQueryParams(queryParams)
                                .build());
                result.add(new PartUrlResponse(partNumber, signedUrl));
            }
            return result;
        } catch (Exception ex) {
            log.warn("Không thể ký URL cho các part của uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public ObjectStat stat(MediaUpload upload) {
        try {
            StatObjectResponse stat = internalClient.statObject(
                    StatObjectArgs.builder()
                            .bucket(upload.getSourceBucket())
                            .object(upload.getSourceKey())
                            .build());
            return new ObjectStat(stat.size(), stat.contentType(), stat.versionId());
        } catch (ErrorResponseException ex) {
            String code = ex.errorResponse() != null ? ex.errorResponse().code() : "";
            if ("NoSuchKey".equals(code) || "NoSuchObject".equals(code) || "NotFound".equals(code)) {
                return null;
            }
            log.warn("Lỗi MinIO khi stat object cho uploadId={}: {}", upload.getId(), code, ex);
            throw MediaException.unavailable();
        } catch (Exception ex) {
            log.warn("Mất kết nối MinIO khi stat object cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public List<UploadedPart> parts(MediaUpload upload) {
        if (!StringUtils.hasText(upload.getMultipartId())) {
            return List.of();
        }
        try {
            ListPartsResponse response = multipartClient
                    .listUploadedParts(
                            upload.getSourceBucket(),
                            properties.getRegion(),
                            upload.getSourceKey(),
                            upload.getMultipartId())
                    .join();
            if (response.result() == null || response.result().partList() == null) {
                return List.of();
            }
            return response.result().partList().stream()
                    .map(p -> new UploadedPart(p.partNumber(), p.partSize(), stripQuotes(p.etag())))
                    .toList();
        } catch (CompletionException ex) {
            if (isNoSuchUpload(ex.getCause())) {
                return List.of();
            }
            log.warn("Lỗi liệt kê part multipart cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        } catch (Exception ex) {
            log.warn("Lỗi liệt kê part multipart cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public void complete(MediaUpload upload, List<MultipartPartRequest> parts) {
        if (!StringUtils.hasText(upload.getMultipartId())) {
            throw MediaException.conflict("MULTIPART_NOT_INITIALIZED");
        }
        try {
            Part[] s3Parts = parts.stream()
                    .sorted(Comparator.comparingInt(MultipartPartRequest::partNumber))
                    .map(p -> new Part(p.partNumber(), p.etag()))
                    .toArray(Part[]::new);

            multipartClient.completeMultipart(
                            upload.getSourceBucket(),
                            properties.getRegion(),
                            upload.getSourceKey(),
                            upload.getMultipartId(),
                            s3Parts)
                    .join();
        } catch (CompletionException ex) {
            if (isNoSuchUpload(ex.getCause()) && stat(upload) != null) {
                return;
            }
            log.warn("Lỗi hoàn tất multipart cho uploadId={}", upload.getId(), ex);
            throw MediaException.conflict("MULTIPART_COMPLETE_FAILED");
        } catch (Exception ex) {
            log.warn("Lỗi hoàn tất multipart cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public void abort(MediaUpload upload) {
        if (!StringUtils.hasText(upload.getMultipartId())) {
            return;
        }
        try {
            multipartClient.abortMultipart(
                            upload.getSourceBucket(),
                            properties.getRegion(),
                            upload.getSourceKey(),
                            upload.getMultipartId())
                    .join();
        } catch (CompletionException ex) {
            if (isNoSuchUpload(ex.getCause())) {
                return;
            }
            log.warn("Lỗi hủy multipart cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        } catch (Exception ex) {
            log.warn("Lỗi hủy multipart cho uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public InputStream read(String bucket, String key, String version) {
        try {
            GetObjectArgs.Builder builder = GetObjectArgs.builder()
                    .bucket(bucket)
                    .object(key);
            if (StringUtils.hasText(version)) {
                builder.versionId(version);
            }
            return internalClient.getObject(builder.build());
        } catch (Exception ex) {
            log.warn("Không thể đọc object từ MinIO bucket={}", bucket, ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public byte[] readRange(String bucket, String key, String version, long offset, long length) {
        try {
            GetObjectArgs.Builder builder = GetObjectArgs.builder()
                    .bucket(bucket)
                    .object(key)
                    .offset(offset)
                    .length(length);
            if (StringUtils.hasText(version)) {
                builder.versionId(version);
            }
            try (InputStream in = internalClient.getObject(builder.build())) {
                return in.readAllBytes();
            }
        } catch (Exception ex) {
            log.warn("Không thể đọc range object từ MinIO bucket={}, key={}", bucket, key, ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public void write(String bucket, String key, Path file, String contentType, boolean publicCache) {
        writeWithTags(bucket, key, file, contentType, publicCache, Map.of());
    }

    @Override
    public void writeWithTags(
            String bucket, String key, Path file, String contentType, boolean publicCache, Map<String, String> tags) {
        Map<String, String> headers = new HashMap<>();
        headers.put(
                "Cache-Control",
                publicCache ? "public, max-age=31536000, immutable" : "no-store");

        Exception lastError = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                UploadObjectArgs.Builder builder = UploadObjectArgs.builder()
                        .bucket(bucket)
                        .object(key)
                        .filename(file.toAbsolutePath().toString())
                        .contentType(contentType)
                        .headers(headers);
                if (tags != null && !tags.isEmpty()) {
                    builder.tags(tags);
                }
                internalClient.uploadObject(builder.build());
                return;
            } catch (java.io.IOException ex) {
                lastError = ex;
                // Xóa socket rảnh bị S3 đóng nửa chừng trước khi thử lại từ file Path (100% repeatable)
                httpClient.connectionPool().evictAll();
                if (attempt < 3) {
                    log.debug("Thử lại ghi object {}/{} lần {} sau lỗi mạng S3: {}", bucket, key, attempt + 1, ex.getMessage());
                }
            } catch (Exception ex) {
                log.warn("Không thể ghi thành phẩm lên MinIO bucket={}, key={}", bucket, key, ex);
                throw MediaException.unavailable();
            }
        }
        log.warn("Không thể ghi thành phẩm lên MinIO sau 3 lần thử bucket={}, key={}", bucket, key, lastError);
        throw MediaException.unavailable();
    }

    @Override
    public void copyObjectWithTags(
            String srcBucket,
            String srcKey,
            String srcVersion,
            String dstBucket,
            String dstKey,
            String contentType,
            Map<String, String> tags) {
        try {
            CopySource.Builder sourceBuilder = CopySource.builder()
                    .bucket(srcBucket)
                    .object(srcKey);
            if (StringUtils.hasText(srcVersion)) {
                sourceBuilder.versionId(srcVersion);
            }

            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", contentType);
            headers.put("Cache-Control", "no-store");

            CopyObjectArgs.Builder argsBuilder = CopyObjectArgs.builder()
                    .bucket(dstBucket)
                    .object(dstKey)
                    .source(sourceBuilder.build())
                    .headers(headers)
                    .metadataDirective(Directive.REPLACE);
            if (tags != null && !tags.isEmpty()) {
                argsBuilder.taggingDirective(Directive.REPLACE).tags(tags);
            }
            internalClient.copyObject(argsBuilder.build());
        } catch (Exception ex) {
            log.warn("Không thể server-side copy object từ {}/{} sang {}/{}", srcBucket, srcKey, dstBucket, dstKey, ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public void clearTags(String bucket, String key) {
        try {
            internalClient.deleteObjectTags(
                    DeleteObjectTagsArgs.builder()
                            .bucket(bucket)
                            .object(key)
                            .build());
        } catch (Exception ex) {
            log.warn("Không thể xóa tag object {}/{}", bucket, key, ex);
        }
    }

    @Override
    public void setTags(String bucket, String key, Map<String, String> tags) {
        try {
            internalClient.setObjectTags(
                    SetObjectTagsArgs.builder()
                            .bucket(bucket)
                            .object(key)
                            .tags(tags)
                            .build());
        } catch (Exception ex) {
            log.warn("Không thể gắn tag {} cho object {}/{}", tags, bucket, key, ex);
        }
    }

    @Override
    public String presignGetUrl(
            String bucket, String key, Duration ttl, String downloadFilename, String overrideContentType) {
        try {
            int expirySeconds = (int) Math.max(60, ttl.toSeconds());
            Map<String, String> queryParams = new LinkedHashMap<>();
            if (StringUtils.hasText(downloadFilename)) {
                String disposition = ContentDisposition.attachment()
                        .filename(downloadFilename, StandardCharsets.UTF_8)
                        .build()
                        .toString();
                queryParams.put("response-content-disposition", disposition);
            }
            if (StringUtils.hasText(overrideContentType)) {
                queryParams.put("response-content-type", overrideContentType);
            }

            GetPresignedObjectUrlArgs.Builder builder = GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(bucket)
                    .object(key)
                    .expiry(expirySeconds, TimeUnit.SECONDS);
            if (!queryParams.isEmpty()) {
                builder.extraQueryParams(queryParams);
            }
            return signerClient.getPresignedObjectUrl(builder.build());
        } catch (Exception ex) {
            log.warn("Không thể ký Presigned GET URL cho {}/{}", bucket, key, ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public void deleteAllVersions(String bucket, String key) {
        try {
            List<DeleteObject> toDelete = new ArrayList<>();
            Iterable<Result<Item>> listed = internalClient.listObjects(
                    ListObjectsArgs.builder()
                            .bucket(bucket)
                            .prefix(key)
                            .includeVersions(true)
                            .build());
            for (Result<Item> res : listed) {
                Item item = res.get();
                if (key.equals(item.objectName())) {
                    toDelete.add(StringUtils.hasText(item.versionId())
                            ? new DeleteObject(key, item.versionId())
                            : new DeleteObject(key));
                }
            }

            if (toDelete.isEmpty()) {
                return;
            }

            Iterable<Result<DeleteError>> errors = internalClient.removeObjects(
                    RemoveObjectsArgs.builder()
                            .bucket(bucket)
                            .objects(toDelete)
                            .build());
            List<String> failed = new ArrayList<>();
            for (Result<DeleteError> errResult : errors) {
                DeleteError err = errResult.get();
                failed.add(err.code() + ":" + err.message());
            }
            if (!failed.isEmpty()) {
                log.warn("Xóa object trên MinIO thất bại một phần: bucket={}, errors={}", bucket, failed);
                throw MediaException.unavailable();
            }
        } catch (MediaException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Không thể xóa object trên MinIO bucket={}", bucket, ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public void ensureBuckets() {
        ensurePrivateBucket(properties.getQuarantineBucket());
        ensurePrivateBucket(properties.getPrivateBucket());
    }

    @Override
    public void ensureLifecycleRules() {
        // 1. Bucket quarantine: tự động xóa mọi file nguồn và hủy multipart dở sau 1 ngày
        applyLifecycleSafely(
                properties.getQuarantineBucket(),
                List.of(new LifecycleRule(
                        Status.ENABLED,
                        new AbortIncompleteMultipartUpload(1),
                        new Expiration((ZonedDateTime) null, 1, null),
                        new RuleFilter(""),
                        "expire-quarantine-1d",
                        new NoncurrentVersionExpiration(1),
                        null,
                        null)));

        // 2. Bucket public & private: tự động xóa các object còn tag status=temp sau 1 ngày
        LifecycleRule tempRule = new LifecycleRule(
                Status.ENABLED,
                null,
                new Expiration((ZonedDateTime) null, 1, null),
                new RuleFilter(new Tag("status", "temp")),
                "expire-temp-media-1d",
                null,
                null,
                null);
        applyLifecycleSafely(properties.getPublicBucket(), List.of(tempRule));
        applyLifecycleSafely(properties.getPrivateBucket(), List.of(tempRule));
    }

    private void applyLifecycleSafely(String bucket, List<LifecycleRule> rules) {
        try {
            internalClient.setBucketLifecycle(
                    SetBucketLifecycleArgs.builder()
                            .bucket(bucket)
                            .config(new LifecycleConfiguration(rules))
                            .build());
            log.info("Đã cấu hình S3/MinIO Lifecycle 1 ngày cho bucket={}", bucket);
        } catch (Exception ex) {
            // Trên AWS S3 production, lifecycle có thể được quản lý bởi IaC/Console và IAM không cấp PutBucketLifecycle
            log.warn("Bỏ qua tự động cấu hình Lifecycle cho bucket={} (vui lòng đảm bảo đã cấu hình trên S3): {}",
                    bucket, ex.getMessage());
        }
    }

    private void ensurePrivateBucket(String bucket) {
        try {
            boolean exists = internalClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
            if (!exists) {
                internalClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
            String policy = internalClient.getBucketPolicy(GetBucketPolicyArgs.builder().bucket(bucket).build());
            if (StringUtils.hasText(policy) && policy.contains("s3:GetObject") && policy.contains("\"*\"")) {
                throw new IllegalStateException("Bucket riêng tư " + bucket + " đang mở public read!");
            }
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể xác minh bucket riêng tư " + bucket, ex);
        }
    }

    private boolean isNoSuchUpload(Throwable cause) {
        if (cause instanceof ErrorResponseException ere && ere.errorResponse() != null) {
            String code = ere.errorResponse().code();
            return "NoSuchUpload".equals(code) || "NoSuchKey".equals(code);
        }
        return false;
    }

    private String stripQuotes(String etag) {
        if (etag == null) {
            return "";
        }
        return etag.replace("\"", "").trim();
    }

    @Override
    public void destroy() {
        httpClient.dispatcher().executorService().shutdown();
        httpClient.connectionPool().evictAll();
    }
}
