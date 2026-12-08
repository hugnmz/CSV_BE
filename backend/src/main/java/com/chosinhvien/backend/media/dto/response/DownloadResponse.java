package com.chosinhvien.backend.media.dto.response;

import java.io.InputStream;

public record DownloadResponse(String filename, long size, InputStream content) {
}
