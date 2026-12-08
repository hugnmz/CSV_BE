package com.chosinhvien.backend.messaging.service;

import java.io.IOException;
import java.nio.file.Path;

public interface ChatAttachmentScanner {
    enum Verdict { CLEAN, INFECTED }
    /** Unavailability/errors must throw; they must never mean CLEAN. */
    Verdict scan(Path file) throws IOException;
}
