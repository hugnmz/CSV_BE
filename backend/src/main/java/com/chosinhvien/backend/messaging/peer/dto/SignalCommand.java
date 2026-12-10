package com.chosinhvien.backend.messaging.peer.dto;

import com.chosinhvien.backend.messaging.enums.PeerSignalKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record SignalCommand(
        @NotNull UUID requestId,
        @NotNull @Valid LinkAuth auth,
        @NotNull UUID negotiationId,
        @NotNull PeerSignalKind kind,
        @Size(max = 49152) String sdp,
        @Valid Ice ice
) {
}
