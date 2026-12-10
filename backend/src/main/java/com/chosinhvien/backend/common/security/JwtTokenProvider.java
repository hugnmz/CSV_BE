package com.chosinhvien.backend.common.security;

import com.chosinhvien.backend.common.security.model.VerifiedAccessToken;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JwtTokenProvider {

    private final AccessTokenRevocations revocations;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.expiration-ms}")
    private long jwtExpirationMs;

    @Value("${jwt.refresh-expiration-ms}")
    private long refreshExpirationMs;

    @Autowired
    public JwtTokenProvider(AccessTokenRevocations revocations) {
        this.revocations = revocations;
    }

    protected JwtTokenProvider() {
        this.revocations = null;
    }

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
        Instant now = Instant.now();
        Instant expiryDate = now.plusMillis(jwtExpirationMs);

        List<String> roles = userPrincipal.getAuthorities().stream()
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

    public VerifiedAccessToken verifyAccessToken(String token) {
        if (token == null || token.length() > 8192) {
            throw new IllegalArgumentException("Invalid access token");
        }

        Claims claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        if (claims.getSubject() == null || claims.getExpiration() == null) {
            throw new IllegalArgumentException("Token is missing required claims");
        }

        Instant expiresAt = claims.getExpiration().toInstant();
        if (!Instant.now().isBefore(expiresAt)) {
            throw new IllegalArgumentException("Token expired");
        }

        String rawSession = claims.get("sid", String.class);
        UUID sessionId = rawSession == null ? null : UUID.fromString(rawSession);
        String fingerprint = DigestUtils.sha256Hex(token);

        if (revocations != null && revocations.revoked(fingerprint, sessionId)) {
            throw new IllegalArgumentException("Access token revoked");
        }

        return new VerifiedAccessToken(
                UUID.fromString(claims.getSubject()),
                expiresAt,
                fingerprint,
                sessionId
        );
    }

    public void revokeAccessToken(String raw) {
        if (raw == null || !raw.startsWith("Bearer ") || raw.length() > 8200) {
            return;
        }

        String token = raw.substring(7);

        try {
            Claims claims = Jwts.parser()
                    .verifyWith(getSigningKey())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String rawSession = claims.get("sid", String.class);
            UUID session = rawSession == null ? null : UUID.fromString(rawSession);

            if (revocations != null && claims.getExpiration() != null) {
                Instant until = claims.getExpiration().toInstant();
                if (session != null && until.isBefore(Instant.now().plusMillis(refreshExpirationMs))) {
                    until = Instant.now().plusMillis(refreshExpirationMs);
                }

                revocations.revoke(DigestUtils.sha256Hex(token), session, until);
            }
        } catch (JwtException | IllegalArgumentException ignored) {
            return;
        }
    }
}
