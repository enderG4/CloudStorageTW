package com.laborator.metadataservice.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ShareTokenServiceTest {

    private static final String SECRET = "test-secret-0123456789-0123456789-abcdef";

    private final ShareTokenService service = new ShareTokenService(SECRET);

    @Test
    void parsesValidShareToken() {
        UUID resourceId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        String token = token(resourceId, "FOLDER", "VIEW", ownerId, "share", 3600);

        ShareClaims claims = service.parse(token).orElseThrow();

        assertThat(claims.resourceId()).isEqualTo(resourceId);
        assertThat(claims.resourceType()).isEqualTo("FOLDER");
        assertThat(claims.permission()).isEqualTo("VIEW");
        assertThat(claims.ownerId()).isEqualTo(ownerId);
        assertThat(claims.canEdit()).isFalse();
    }

    @Test
    void rejectsAccessTokens() {
        String token = token(UUID.randomUUID(), "FILE", "EDIT", UUID.randomUUID(), "access", 3600);

        assertThat(service.parse(token)).isEmpty();
    }

    @Test
    void rejectsExpiredTokens() {
        String token = token(UUID.randomUUID(), "FILE", "EDIT", UUID.randomUUID(), "share", -60);

        assertThat(service.parse(token)).isEmpty();
    }

    @Test
    void rejectsGarbage() {
        assertThat(service.parse("not-a-jwt")).isEmpty();
        assertThat(service.parse(null)).isEmpty();
        assertThat(service.parse(" ")).isEmpty();
    }

    private String token(UUID resourceId, String type, String permission, UUID ownerId,
                         String typ, long expiresInSeconds) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(ownerId.toString())
                .claim("typ", typ)
                .claim("sid", UUID.randomUUID().toString())
                .claim("rid", resourceId.toString())
                .claim("rt", type)
                .claim("perm", permission)
                .claim("owner", ownerId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expiresInSeconds)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }
}
