package com.chosinhvien.backend.messaging.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/** Separate bucket/version boundary; listing storage never serves chat objects. */
public interface ChatAttachmentStorage {
    record ObjectRef(String key, String version) { }
    void ensurePrivate() throws IOException;
    ObjectRef write(String key, Path file) throws IOException;
    InputStream read(ObjectRef object) throws IOException;
    void delete(ObjectRef object) throws IOException;
}
