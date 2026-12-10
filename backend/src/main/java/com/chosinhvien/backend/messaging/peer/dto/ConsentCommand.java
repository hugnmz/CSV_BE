package com.chosinhvien.backend.messaging.peer.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record ConsentCommand(
        @NotNull @Valid LinkAuth auth,
        boolean allowed
) {
}
