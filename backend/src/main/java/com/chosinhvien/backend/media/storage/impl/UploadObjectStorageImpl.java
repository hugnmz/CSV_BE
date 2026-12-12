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
import io.minio.messages.DeleteError;
import io.minio.messages.DeleteObject;
import io.minio.messages.Item;
import io.minio.messages.Part;
import lombok.extern.slf4j.Slf4j;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

/**
 * Triển khai lưu trữ MinIO cho pipeline media mới.
 * Tách riêng 2 client: internalClient (đọc/ghi/xóa nội bộ) và signerClient (chỉ ký URL/POST Policy cho host public).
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

        // Không giữ idle socket (maxIdleConnections=0) + ép HTTP/1.1 + Connection: close
        // để tránh AWS S3 đóng kết nối keep-alive trước khiến putObject (one-shot InputStream)
        // bị EOFException / unexpected end of stream (OkHttp không thể tự retry one-shot body).
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .callTimeout(120, TimeUnit.SECONDS)
                .protocols(List.of(Protocol.HTTP_1_1))
                .connectionPool(new ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
                .addNetworkInterceptor(chain -> chain.proceed(
                        chain.request().newBuilder().header("Connection", "close").build()))
                .retryOnConnectionFailure(true)
                .build();

        // Client nội bộ kết nối thẳng tới endpoint nội bộ của MinIO (dùng cho stat/read/write/delete/multipart)
        this.internalClient = MinioClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .region(properties.getRegion())
                .httpClient(httpClient)
                .build();

        // Client async bọc multipart sử dụng cùng credential nội bộ
        MinioAsyncClient asyncClient = MinioAsyncClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .region(properties.getRegion())
                .httpClient(httpClient)
                .build();
        this.multipartClient = new MinioMultipartClient(asyncClient);

        // Client ký URL dùng credential riêng (chỉ có quyền ghi quarantine) và ký đúng host public mà trình duyệt gọi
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
            // Tạo phiên multipart trên bucket quarantine và trả về uploadId duy nhất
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
            // Với file > 10 MiB: trả metadata phiên multipart, client sẽ xin presigned PUT URL theo lô part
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
            // Với file <= 10 MiB: dùng S3 POST Policy ép chặt key, Content-Type và đúng khoảng dung lượng tại storage
            ZonedDateTime expiry = ZonedDateTime.ofInstant(expiresAt, ZoneOffset.UTC);
            PostPolicy policy = new PostPolicy(upload.getSourceBucket(), expiry);
            policy.addEqualsCondition("key", upload.getSourceKey());
            policy.addEqualsCondition("Content-Type", upload.getDeclaredType());
            policy.addContentLengthRangeCondition(upload.getSourceSize(), upload.getSourceSize());

            Map<String, String> formData = new LinkedHashMap<>(signerClient.getPresignedPostFormData(policy));
            formData.put("key", upload.getSourceKey());
            formData.put("Content-Type", upload.getDeclaredType());

            // Xây dựng URL gốc của bucket quarantine theo đúng publicEndpoint đã ký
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
    public List<PartUrlResponse> partUrls(
            MediaUpload upload, List<Integer> partNumbers, Instant expiresAt) {
        if (!StringUtils.hasText(upload.getMultipartId())) {
            throw MediaException.conflict("MULTIPART_NOT_INITIALIZED");
        }
        int expirySeconds = (int) Math.max(60, Duration.between(Instant.now(), expiresAt).toSeconds());
        List<PartUrlResponse> result = new ArrayList<>(partNumbers.size());

        try {
            // Ký riêng từng presigned PUT URL gắn uploadId và partNumber trong query params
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
            // Kiểm tra object đã tồn tại trên quarantine chưa và lấy size/contentType/versionId thực tế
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
            // Ánh xạ danh sách part trả về từ MinIO sang DTO gọn nhẹ cho client đối soát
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
            // Xử lý retry lũy đẳng: nếu phiên multipart đã hoàn tất ở lần gọi trước nhưng client mất response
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
            // Lũy đẳng: bỏ qua nếu phiên multipart đã được hủy hoặc không còn tồn tại trên MinIO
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
            // Đọc đúng versionId đã xác nhận khi bucket có bật versioning để chống ghi đè sau confirm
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
    public void write(String bucket, String key, Path file, String contentType, boolean publicCache) {
        try {
            long size = Files.size(file);
            Map<String, String> headers = new HashMap<>();
            // Chỉ gắn cache immutable cho artifact public có key bất biến; file private luôn cấm cache
            headers.put(
                    "Cache-Control",
                    publicCache ? "public, max-age=31536000, immutable" : "no-store");

            try (InputStream in = Files.newInputStream(file)) {
                internalClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(bucket)
                                .object(key)
                                .stream(in, size, -1)
                                .contentType(contentType)
                                .headers(headers)
                                .build());
            }
        } catch (Exception ex) {
            log.warn("Không thể ghi thành phẩm lên MinIO bucket={}", bucket, ex);
            throw MediaException.unavailable();
        }
    }

    @Override
    public void deleteAllVersions(String bucket, String key) {
        try {
            // Liệt kê mọi version của đúng objectKey (bao gồm cả noncurrent version nếu bucket bật versioning)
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

            // Duyệt toàn bộ Iterable<Result<DeleteError>> theo mục 8 đặc tả để không bỏ sót lỗi xóa từng object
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
        // Đảm bảo bucket quarantine và private tồn tại và tuyệt đối không gắn policy public read
        ensurePrivateBucket(properties.getQuarantineBucket());
        ensurePrivateBucket(properties.getPrivateBucket());
    }

    private void ensurePrivateBucket(String bucket) {
        try {
            boolean exists = internalClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
            if (!exists) {
                internalClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
            // Kiểm tra không có bucket policy public-read bị gắn nhầm trên bucket riêng tư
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
