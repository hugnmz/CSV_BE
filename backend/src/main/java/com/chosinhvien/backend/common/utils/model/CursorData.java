package com.chosinhvien.backend.common.utils.model;

import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CursorData {

    private String sortValue;
    private UUID id;
}
