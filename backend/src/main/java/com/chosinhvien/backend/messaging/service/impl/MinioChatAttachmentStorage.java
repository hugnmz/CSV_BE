package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.config.ChatAttachmentProperties;
import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage;
import com.chosinhvien.backend.messaging.service.model.StorageObjectRef;
import io.minio.BucketExistsArgs;
import io.minio.DeleteBucketPolicyArgs;
import io.minio.GetObjectArgs;
import io.minio.ListObjectsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.ObjectWriteResponse;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.Result;
import io.minio.messages.Item;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class MinioChatAttachmentStorage implements ChatAttachmentStorage {

    private final MinioClient minio;
    private final ChatAttachmentProperties properties;

    @Override
    public void ensurePrivate() throws IOException {
        try {
            String bucket = properties.getBucket();
            if (!minio.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                minio.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }

            minio.deleteBucketPolicy(DeleteBucketPolicyArgs.builder().bucket(bucket).build());
        } catch (Exception exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public StorageObjectRef write(String key, Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            ObjectWriteResponse response = minio.putObject(
                    PutObjectArgs.builder()
                            .bucket(properties.getBucket())
                            .object(key)
                            .stream(input, Files.size(file), 16L * 1024 * 1024)
                            .contentType("application/octet-stream")
                            .build()
            );

            return new StorageObjectRef(key, response.versionId());
        } catch (Exception exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public InputStream read(StorageObjectRef object) throws IOException {
        try {
            return minio.getObject(
                    GetObjectArgs.builder()
                            .bucket(properties.getBucket())
                            .object(object.key())
                            .versionId(object.version())
                            .build()
            );
        } catch (Exception exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public void delete(StorageObjectRef object) throws IOException {
        try {
            if (object.version() != null) {
                remove(object.key(), object.version());
                return;
            }

            Iterable<Result<Item>> results = minio.listObjects(
                    ListObjectsArgs.builder()
                            .bucket(properties.getBucket())
                            .prefix(object.key())
                            .includeVersions(true)
                            .recursive(true)
                            .build()
            );

            for (Result<Item> result : results) {
                Item item = result.get();
                if (item.objectName().equals(object.key())) {
                    remove(item.objectName(), item.versionId());
                }
            }
        } catch (Exception exception) {
            throw unavailable(exception);
        }
    }

    private void remove(String key, String version) throws Exception {
        minio.removeObject(
                RemoveObjectArgs.builder()
                        .bucket(properties.getBucket())
                        .object(key)
                        .versionId(version)
                        .build()
        );
    }

    private IOException unavailable(Exception cause) {
        return new IOException("Private chat storage unavailable", cause);
    }
}
