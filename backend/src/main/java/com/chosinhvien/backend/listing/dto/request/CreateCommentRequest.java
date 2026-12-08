package com.chosinhvien.backend.listing.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateCommentRequest {

    @NotBlank(message = "Nội dung bình luận không được để trống")
    private String content;

    private UUID parentId;
}
