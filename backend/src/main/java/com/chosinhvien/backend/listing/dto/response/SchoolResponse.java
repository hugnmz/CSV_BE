package com.chosinhvien.backend.listing.dto.response;

import java.util.UUID;

public record SchoolResponse(
        UUID id,
        String code,
        String name,
        String logoUrl
) {
}
