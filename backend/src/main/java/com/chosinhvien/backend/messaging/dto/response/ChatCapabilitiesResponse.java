package com.chosinhvien.backend.messaging.dto.response;

public record ChatCapabilitiesResponse(
        int protocolVersion,
        boolean durable,
        boolean peer,
        boolean attachments,
        boolean call
) {
}
