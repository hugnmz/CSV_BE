package com.chosinhvien.backend.media.storage.impl;

import com.chosinhvien.backend.media.storage.ObjectStorage;
import io.minio.*;
import io.minio.http.Method;
import io.minio.messages.DeleteError;
import io.minio.messages.DeleteObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class MinioObjectStorage implements ObjectStorage {

    private final MinioClient minioClient;
    private final MinioClient presigningClient;

    public MinioObjectStorage(MinioClient minioClient,
            @Value("${minio.public-url:${minio.endpoint}}") String publicEndpoint,
            @Value("${minio.access-key}") String accessKey,
            @Value("${minio.secret-key}") String secretKey,
            @Value("${minio.region:us-east-1}") String region) {
        this.minioClient = minioClient;
        // Sign the externally reachable Host. Rewriting an internal presigned URL
        // afterwards invalidates its signature. A fixed region avoids network I/O
        // through the public tunnel while generating the URL.
        this.presigningClient = MinioClient.builder()
                .endpoint(publicEndpoint)
                .credentials(accessKey, secretKey)
                .region(region)
                .build();
    }

    @Value("${minio.bucket:listing-images}")
    private String bucket;

    // Tạo presign URL để FE update file trức tiếp
    @Override
    public String generateUploadUrl(String objectKey, String contentType) {

        try{
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", contentType);

            return presigningClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.PUT)
                            .bucket(bucket)
                            .object(objectKey)
                            .expiry(15, TimeUnit.MINUTES)
                            .extraHeaders(headers)
                            .build()
            );
        } catch (Exception e) {
            throw new RuntimeException("Cannot generate upload URL", e);
        }

    }

    @Override
    public String generateDownloadUrl(String objectKey) {
        try{
            return presigningClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .object(objectKey)
                            .method(Method.GET)
                            .bucket(bucket)
                            .expiry(20, TimeUnit.MINUTES)
                            .build()
            );
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void delete(String objectKey) {
        try{
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .object(objectKey)
                            .bucket(bucket)
                            .build()
            );
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public StatObjectResponse exists(String objectKey) {
        try {
            return minioClient.statObject(StatObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (io.minio.errors.ErrorResponseException e) {
            if ("NoSuchKey".equals(e.errorResponse().code())) {
                return null;
            }
            throw new RuntimeException("MinIO error", e);
        } catch (Exception e) {
            throw new RuntimeException("MinIO connection error", e);
        }
    }

    @Override
    public void deleteMultiObject(List<String> objectKeys) {

        List<DeleteObject> deleteObjects = objectKeys.stream().map(
                DeleteObject::new
        ).toList();

        try{
            Iterable<Result<DeleteError>>results = minioClient.removeObjects(
                    RemoveObjectsArgs.builder()
                            .bucket(bucket)
                            .objects(deleteObjects)
                            .build()
            );

            for(Result<DeleteError> deleteErrorResult : results){
                DeleteError error = deleteErrorResult.get();
                log.error("Lỗi khi xóa file: {}, lý do: {}", error.objectName(), error.message());
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

}
