package com.chosinhvien.backend.listing.dto.request;

import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TextbookDetailDto {

    @Size(max = 50, message = "Mã môn học không được vượt quá 50 ký tự")
    private String courseCode;

    @Size(max = 150, message = "Tên giảng viên không được vượt quá 150 ký tự")
    private String lecturerName;

    @Size(max = 50, message = "Tái bản / Phiên bản không được vượt quá 50 ký tự")
    private String edition;
}
