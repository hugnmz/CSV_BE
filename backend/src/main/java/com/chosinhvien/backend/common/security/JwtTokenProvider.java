package com.chosinhvien.backend.common.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Date;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Component
public class JwtTokenProvider {
    private final AccessTokenRevocations revocations;
    @org.springframework.beans.factory.annotation.Autowired
    public JwtTokenProvider(AccessTokenRevocations revocations) { this.revocations = revocations; }
    protected JwtTokenProvider() { this.revocations = null; }

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.expiration-ms}") // 15 phút
    private long jwtExpirationMs;
    @Value("${jwt.refresh-expiration-ms}")
    private long refreshExpirationMs;

    private SecretKey getSigningKey() {
        try {
            byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
            return Keys.hmacShaKeyFor(keyBytes);
        } catch (Exception e) {
            byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
            return Keys.hmacShaKeyFor(keyBytes);
        }
    }

    public String generateAccessToken(UserPrincipal userPrincipal) {
        return generateAccessToken(userPrincipal, UUID.randomUUID());
    }

    public String generateAccessToken(UserPrincipal userPrincipal, UUID sessionId) {
        Instant now =Instant.now();
        Instant expiryDate = now.plusMillis(jwtExpirationMs);

        var roles = userPrincipal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userPrincipal.getId().toString())
                .claim("sid", sessionId.toString())
                .claim("email", userPrincipal.getEmail())
                .claim("roles", roles)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiryDate))
                .signWith(getSigningKey())
                .compact();
    }

    public UUID getUserIdFromJWT(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        return UUID.fromString(claims.getSubject());
    }

    public boolean validateToken(String authToken) {
        try {
            verifyAccessToken(authToken);
            return true;
        } catch (ExpiredJwtException e) {
            log.debug("Access token expired");
        } catch (UnsupportedJwtException e) {
            log.debug("Unsupported access token");
        } catch (JwtException e) {
            log.debug("Invalid access token");
        } catch (IllegalArgumentException e) {
            log.debug("Invalid access token claims");
        }

        return false;
    }

    public record VerifiedAccessToken(
            UUID userId,
            Instant expiresAt,
            String fingerprint,
            UUID sessionId
    ) {
        public VerifiedAccessToken(UUID userId, Instant expiresAt) { this(userId, expiresAt, null, null); }
    }

    public VerifiedAccessToken verifyAccessToken(String token) {
        if (token == null || token.length() > 8192) throw new IllegalArgumentException("Invalid access token");
        Claims claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        if (claims.getSubject() == null ||
                claims.getExpiration() == null) {
            throw new IllegalArgumentException(
                    "Token is missing required claims"
            );
        }

        Instant expiresAt = claims.getExpiration().toInstant();

        if (!Instant.now().isBefore(expiresAt)) {
            throw new IllegalArgumentException("Token expired");
        }

        UUID sessionId = claims.get("sid", String.class) == null ? null : UUID.fromString(claims.get("sid", String.class));
        String fingerprint = org.apache.commons.codec.digest.DigestUtils.sha256Hex(token);
        if (revocations != null && revocations.revoked(fingerprint, sessionId)) {
            throw new IllegalArgumentException("Access token revoked");
        }
        return new VerifiedAccessToken(
                UUID.fromString(claims.getSubject()),
                expiresAt, fingerprint, sessionId
        );
    }

    public void revokeAccessToken(String raw) {
        if (raw == null || !raw.startsWith("Bearer ") || raw.length() > 8200) return;
        String token = raw.substring(7);
        try {
            Claims claims = Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token).getPayload();
            UUID session = claims.get("sid", String.class) == null ? null : UUID.fromString(claims.get("sid", String.class));
            if (revocations != null && claims.getExpiration() != null) {
                Instant until = claims.getExpiration().toInstant();
                if (session != null && until.isBefore(Instant.now().plusMillis(refreshExpirationMs))) {
                    until = Instant.now().plusMillis(refreshExpirationMs);
                }
                revocations.revoke(org.apache.commons.codec.digest.DigestUtils.sha256Hex(token), session, until);
            }
        } catch (JwtException | IllegalArgumentException invalid) {
            // Logout remains idempotent for already expired/invalid bearer tokens.
        }
    }
}

