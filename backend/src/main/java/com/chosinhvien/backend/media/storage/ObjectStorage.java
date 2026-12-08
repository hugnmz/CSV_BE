package com.chosinhvien.backend.media.storage;

import io.minio.StatObjectResponse;

import java.io.InputStream;
import java.util.List;

public interface ObjectStorage {

    String generateUploadUrl(String objectKey, String contentType);

    String generateDownloadUrl(String objectKey);

    void delete(String objectKey);

    StatObjectResponse exists(String objectKey);

    void deleteMultiObject(List<String> objectKeys);

}
