package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.common.security.UserPrincipal;
import java.time.Instant;
import org.springframework.security.authentication.AbstractAuthenticationToken;

public final class ChatAuthenticationToken extends AbstractAuthenticationToken {

    private final UserPrincipal userPrincipal;
    private final Instant expiresAt;
    private final String fingerprint;
    private final java.util.UUID sessionId;
    private final java.util.concurrent.atomic.AtomicBoolean active = new java.util.concurrent.atomic.AtomicBoolean(true);

    public ChatAuthenticationToken(
            UserPrincipal principal,
            Instant expiresAt
    ) {
        this(principal, expiresAt, null, null);
    }

    public ChatAuthenticationToken(UserPrincipal principal, Instant expiresAt, String fingerprint, java.util.UUID sessionId) {
        super(principal.getAuthorities());
        this.userPrincipal = principal;
        this.expiresAt = expiresAt;
        this.fingerprint = fingerprint; this.sessionId = sessionId;
        super.setAuthenticated(true);
    }
    public String fingerprint() { return fingerprint; }
    public java.util.UUID sessionId() { return sessionId; }
    @Override public boolean isAuthenticated() { return active.get() && super.isAuthenticated(); }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public UserPrincipal getPrincipal() {
        return userPrincipal;
    }

    @Override
    public String getName(){
        return userPrincipal.getId().toString();
    }

    public boolean isExpired() {
        return !Instant.now().isBefore(expiresAt);
    }

    @Override
    public void setAuthenticated(boolean authenticated) {
        if (authenticated) {
            throw new IllegalArgumentException(
                    "Use the authenticated constructor"
            );
        }

        super.setAuthenticated(false);
        active.set(false);
    }

}
