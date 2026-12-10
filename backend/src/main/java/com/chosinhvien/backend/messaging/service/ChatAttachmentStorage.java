package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.service.model.StorageObjectRef;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

public interface ChatAttachmentStorage {

    void ensurePrivate() throws IOException;

    StorageObjectRef write(String key, Path file) throws IOException;

    InputStream read(StorageObjectRef object) throws IOException;

    void delete(StorageObjectRef object) throws IOException;
}
