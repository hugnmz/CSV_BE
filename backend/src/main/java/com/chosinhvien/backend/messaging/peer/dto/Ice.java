package com.chosinhvien.backend.messaging.peer.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record Ice(
        @NotNull @Size(max = 2048) String candidate,
        @Size(max = 32) String sdpMid,
        @Min(0) @Max(8) Integer sdpMLineIndex,
        @Size(max = 256) String usernameFragment
) {
}
