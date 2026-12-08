package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record CompleteMultipartRequest(@NotEmpty @Size(max = 20) List<@Valid Part> parts) {
    public record Part(@Min(1) @Max(20) int partNumber, @NotBlank @Size(max = 200) String etag) {}
}