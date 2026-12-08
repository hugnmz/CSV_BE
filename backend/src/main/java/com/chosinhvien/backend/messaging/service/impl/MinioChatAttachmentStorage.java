package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.config.ChatAttachmentProperties;
import com.chosinhvien.backend.messaging.service.ChatAttachmentStorage;
import io.minio.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** No presigned PUTs: only backend-generated immutable keys may be written. */
@Component @RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class MinioChatAttachmentStorage implements ChatAttachmentStorage {
    private final MinioClient minio;
    private final ChatAttachmentProperties properties;

    @Override public void ensurePrivate() throws IOException {
        try {
            String bucket = properties.getBucket();
            if (!minio.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                minio.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
            minio.deleteBucketPolicy(DeleteBucketPolicyArgs.builder().bucket(bucket).build());
        } catch (Exception exception) { throw unavailable(exception); }
    }

    @Override public ObjectRef write(String key, Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            ObjectWriteResponse response = minio.putObject(PutObjectArgs.builder().bucket(properties.getBucket())
                    // The hard limit is 10 MiB. A single PUT avoids abandoned multipart uploads.
                    .object(key).stream(input, Files.size(file), 16L * 1024 * 1024).contentType("application/octet-stream").build());
            return new ObjectRef(key, response.versionId());
        } catch (Exception exception) { throw unavailable(exception); }
    }
    @Override public InputStream read(ObjectRef object) throws IOException {
        try {
            return minio.getObject(GetObjectArgs.builder().bucket(properties.getBucket()).object(object.key())
                    .versionId(object.version()).build());
        } catch (Exception exception) { throw unavailable(exception); }
    }
    @Override public void delete(ObjectRef object) throws IOException {
        try {
            if (object.version() != null) {
                remove(object.key(), object.version());
            } else {
                // Cleanup records may predate the PUT response. Delete all versions of this
                // backend-generated immutable key, including delete markers on versioned buckets.
                for (var result : minio.listObjects(ListObjectsArgs.builder().bucket(properties.getBucket())
                        .prefix(object.key()).includeVersions(true).recursive(true).build())) {
                    var item = result.get();
                    if (item.objectName().equals(object.key())) remove(item.objectName(), item.versionId());
                }
            }
        } catch (Exception exception) { throw unavailable(exception); }
    }
    private void remove(String key, String version) throws Exception {
        minio.removeObject(RemoveObjectArgs.builder().bucket(properties.getBucket()).object(key).versionId(version).build());
    }
    private IOException unavailable(Exception cause) { return new IOException("Private chat storage unavailable", cause); }
}
