package com.chosinhvien.backend.messaging.peer.dto;

import java.util.List;

public record IceServer(
        List<String> urls,
        String username,
        String credential
) {
}
