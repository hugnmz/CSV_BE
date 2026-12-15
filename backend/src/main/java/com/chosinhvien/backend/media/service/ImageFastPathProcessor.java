package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Bộ xử lý ảnh đồng bộ CDR (Content Disarm & Reconstruction) sinh ảnh WebP sạch.
 */
public interface ImageFastPathProcessor {

    List<RenderedArtifact> process(Path sourceFile, Path workDir, UploadPurpose purpose)
            throws IOException, InterruptedException;
}
