package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.entity.MediaUpload;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Hợp đồng tải bản chụp (snapshot) bất biến từ quarantine và tính toán/xác minh checksum SHA-256.
 */
public interface MediaSnapshotService {

    // Tải tệp nguồn đúng 1 lần vào workDir và xác minh kích thước + SHA-256 chống ghi đè sau confirm
    Path downloadVerified(MediaUpload upload, Path workDir) throws IOException;

    // Tính SHA-256 cho một tệp cục bộ bất kỳ trên đĩa
    String computeSha256(Path file) throws IOException;
}
