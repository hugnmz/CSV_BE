package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Khởi tạo theo lô tối đa 15 tệp trong 1 HTTP request và 1 transaction DB ngắn. */
public record BatchInitMediaUploadRequest(
        @NotEmpty @Size(max = 15) List<@Valid InitMediaUploadRequest> items) {}
