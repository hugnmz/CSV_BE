package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.common.VirusScanVerdict;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Port quét mã độc (Dependency Inversion): worker không phụ thuộc cứng vào giao thức TCP ClamAV.
 */
public interface MediaVirusScanner {

    // Quét file snapshot cục bộ; mọi lỗi mạng/timeout/response cắt cụt phải ném IOException (fail-closed)
    VirusScanVerdict scan(Path file) throws IOException;
}
