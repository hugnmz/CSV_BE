package com.chosinhvien.backend.media.dto.response;

public record ReferenceResponse(String filename, long size, String bucket, String key) {
}
