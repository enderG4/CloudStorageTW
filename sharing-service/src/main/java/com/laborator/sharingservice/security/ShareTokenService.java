package com.laborator.sharingservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

@Service
public class ShareTokenService {

    private final SecretKey key;

    public ShareTokenService(@Value("${app.jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 bytes long");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    public String issue(UUID shareId, UUID resourceId, String resourceType, String permission,
                        UUID ownerId, Instant expiresAt) {
        return Jwts.builder()
                .subject(ownerId.toString())
                .claim("typ", "share")
                .claim("sid", shareId.toString())
                .claim("rid", resourceId.toString())
                .claim("rt", resourceType)
                .claim("perm", permission)
                .claim("owner", ownerId.toString())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
    }

    public Optional<ShareClaims> parse(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!"share".equals(claims.get("typ", String.class))) {
                return Optional.empty();
            }
            String shareId = claims.get("sid", String.class);
            String resourceId = claims.get("rid", String.class);
            String ownerId = claims.get("owner", String.class);
            if (shareId == null || resourceId == null || ownerId == null) {
                return Optional.empty();
            }
            return Optional.of(new ShareClaims(
                    UUID.fromString(shareId),
                    UUID.fromString(resourceId),
                    claims.get("rt", String.class),
                    claims.get("perm", String.class),
                    UUID.fromString(ownerId),
                    claims.getExpiration().toInstant()
            ));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
