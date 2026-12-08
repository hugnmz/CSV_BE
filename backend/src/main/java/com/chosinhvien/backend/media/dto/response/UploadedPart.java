package com.chosinhvien.backend.media.dto.response;

public record UploadedPart(int partNumber, long size, String etag) {}