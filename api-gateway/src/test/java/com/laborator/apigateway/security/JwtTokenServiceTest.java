package com.laborator.apigateway.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenServiceTest {

    private static final String SECRET = "test-secret-0123456789-0123456789-abcdef";

    private final JwtTokenService service = new JwtTokenService(SECRET);

    @Test
    void parsesAccessToken() {
        UUID userId = UUID.randomUUID();
        String token = token(userId, "access", 3600);

        UserClaims claims = service.parseAccessToken(token);

        assertThat(claims.userId()).isEqualTo(userId);
        assertThat(claims.email()).isEqualTo("ion@student.ro");
        assertThat(claims.role()).isEqualTo("USER");
    }

    @Test
    void rejectsShareToken() {
        String token = token(UUID.randomUUID(), "share", 3600);

        assertThatThrownBy(() -> service.parseAccessToken(token))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsExpiredToken() {
        String token = token(UUID.randomUUID(), "access", -60);

        assertThatThrownBy(() -> service.parseAccessToken(token)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void rejectsForeignSignature() {
        JwtTokenService other = new JwtTokenService("another-secret-0123456789-0123456789-xyz");
        String token = token(UUID.randomUUID(), "access", 3600);

        assertThatThrownBy(() -> other.parseAccessToken(token)).isInstanceOf(RuntimeException.class);
    }

    private String token(UUID userId, String type, long expiresIn) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("email", "ion@student.ro")
                .claim("username", "ion.popescu")
                .claim("name", "Ion Popescu")
                .claim("role", "USER")
                .claim("typ", type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expiresIn)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }
}
