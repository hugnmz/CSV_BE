package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.constraints.NotNull;

public record VisibilityRequest(boolean hidden, @NotNull Long version) {
}
