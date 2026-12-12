package com.chosinhvien.backend.listing.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateMarketPostRequest {

    @NotBlank(message = "Tiêu đề tin đăng không được để trống")
    @Size(max = 255, message = "Tiêu đề không được vượt quá 255 ký tự")
    private String title;

    @NotBlank(message = "Mô tả tin đăng không được để trống")
    private String description;

    @NotNull(message = "Giá sản phẩm không được để trống")
    @DecimalMin(value = "0.0", message = "Giá sản phẩm phải lớn hơn hoặc bằng 0")
    private BigDecimal price;

    private UUID locationId;

    @Size(max = 15, message = "Tối đa 15 tệp media cho mỗi tin đăng")
    private List<UUID> mediaAssetIds;

    @NotNull(message = "Phiên bản (version) là bắt buộc để kiểm soát tranh chấp đồng thời")
    private Long version;

    @Valid
    private TextbookDetailDto textbookDetail;
}
