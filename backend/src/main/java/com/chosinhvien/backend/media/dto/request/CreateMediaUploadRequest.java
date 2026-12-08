package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateMediaUploadRequest {

    @NotBlank(message = "Tên file không được để trống")
    private String filename;

    @NotBlank(message = "MIME type không được để trống")
    private String mimeType;

    @NotNull(message = "Kích thước file không được để trống")
    @Positive(message = "Kích thước file phải lớn hơn 0")
    private Long fileSize;

    // Tùy chọn: checksum SHA-256 từ client nếu client đã tính sẵn
    private String checksum;
}
