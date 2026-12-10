package com.chosinhvien.backend.common.security.model;

import java.util.Set;
import java.util.UUID;

public record RevocationSnapshot(
        Set<String> fingerprints,
        Set<UUID> sessions,
        Set<UUID> inactiveAccounts
) {

    public RevocationSnapshot(Set<String> fingerprints, Set<UUID> sessions) {
        this(fingerprints, sessions, Set.of());
    }
}
