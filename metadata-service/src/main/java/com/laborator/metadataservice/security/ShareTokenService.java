package com.laborator.metadataservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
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
            String resourceIdValue = claims.get("rid", String.class);
            String ownerIdValue = claims.get("owner", String.class);
            if (resourceIdValue == null || ownerIdValue == null) {
                return Optional.empty();
            }
            UUID resourceId = UUID.fromString(resourceIdValue);
            UUID ownerId = UUID.fromString(ownerIdValue);
            String resourceType = claims.get("rt", String.class);
            String permission = claims.get("perm", String.class);
            String shareId = claims.get("sid", String.class);

            return Optional.of(new ShareClaims(
                    shareId == null ? null : UUID.fromString(shareId),
                    resourceId,
                    resourceType,
                    permission,
                    ownerId
            ));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
