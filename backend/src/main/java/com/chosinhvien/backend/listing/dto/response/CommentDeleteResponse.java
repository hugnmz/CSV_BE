package com.chosinhvien.backend.listing.dto.response;

import java.util.UUID;

public record CommentDeleteResponse(
        UUID id,
        boolean hasReplies
) {
}
