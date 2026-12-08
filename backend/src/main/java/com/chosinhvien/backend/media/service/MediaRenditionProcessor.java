package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Strategy interface tuân thủ Open/Closed Principle (OCP) cho các bộ sinh thành phẩm media (ảnh, video, ...).
 * Khi cần hỗ trợ thêm loại media mới chỉ cần thêm implementation mới mà không phải sửa MediaJobProcessorImpl.
 */
public interface MediaRenditionProcessor {

    // Xác định processor này có hỗ trợ loại media tương ứng hay không
    boolean supports(UploadKind kind);

    // Chuyển mã / tối ưu và sinh các artifact thành phẩm từ snapshot nguồn vào thư mục tạm workDir
    List<RenderedArtifact> process(Path snapshot, Path workDir) throws IOException, InterruptedException;
}
