package com.chosinhvien.backend.common.http;
import lombok.*;
import java.util.List;


@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CursorPageResponse<T> {

    private List<T> content;
    private String nextCursor;
    private boolean hasNext;
    private int pageSize;
}
