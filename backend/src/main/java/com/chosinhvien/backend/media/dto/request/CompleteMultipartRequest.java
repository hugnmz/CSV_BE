package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CompleteMultipartRequest(
        @NotEmpty @Size(max = 20) List<@Valid MultipartPartRequest> parts
) {
}
