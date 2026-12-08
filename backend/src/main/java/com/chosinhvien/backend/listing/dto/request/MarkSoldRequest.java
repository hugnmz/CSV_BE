package com.chosinhvien.backend.listing.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MarkSoldRequest {

    @NotNull(message = "Phiên bản (version) là bắt buộc để kiểm soát tranh chấp đồng thời")
    private Long version;
}
