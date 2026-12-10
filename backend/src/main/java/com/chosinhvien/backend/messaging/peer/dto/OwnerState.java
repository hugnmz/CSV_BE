package com.chosinhvien.backend.messaging.peer.dto;

import java.util.List;

public record OwnerState(
        OwnerView owner,
        List<LinkView> links
) {
}
