package com.chosinhvien.backend.listing.dto.response;

import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CategoryResponse {

    private UUID id;
    private String code;
    private String name;
    private UUID parentId;
    private Boolean isTextbook;
    private String iconUrl;
}
