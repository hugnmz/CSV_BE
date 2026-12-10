package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.enums.AttachmentScanVerdict;
import java.io.IOException;
import java.nio.file.Path;

public interface ChatAttachmentScanner {

    AttachmentScanVerdict scan(Path file) throws IOException;
}
