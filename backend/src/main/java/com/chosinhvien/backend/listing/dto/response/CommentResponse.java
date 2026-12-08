package com.chosinhvien.backend.listing.dto.response;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CommentResponse {

    private UUID id;
    private UUID marketPostId;
    private AuthorSummaryResponse author;
    private String content;
    private UUID parentId;
    private Boolean isDeleted;
    private Instant createdAt;
    private Instant updatedAt;
}
