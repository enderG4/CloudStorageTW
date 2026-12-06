package com.laborator.authservice.service;

import com.laborator.authservice.model.Role;
import com.laborator.authservice.model.UserAccount;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "test-secret-0123456789-0123456789-abcdef";

    @Test
    void issuedTokenContainsUserClaims() {
        JwtService jwtService = new JwtService(SECRET, 3600);
        UserAccount user = user();

        JwtService.IssuedToken issued = jwtService.issue(user);
        Claims claims = jwtService.parse(issued.token());

        assertThat(issued.expiresIn()).isEqualTo(3600);
        assertThat(claims.getSubject()).isEqualTo(user.getId().toString());
        assertThat(claims.get("email", String.class)).isEqualTo("ion@student.ro");
        assertThat(claims.get("username", String.class)).isEqualTo("ion.popescu");
        assertThat(claims.get("role", String.class)).isEqualTo("USER");
        assertThat(claims.get("typ", String.class)).isEqualTo("access");
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService jwtService = new JwtService(SECRET, -60);
        String token = jwtService.issue(user()).token();

        assertThatThrownBy(() -> jwtService.parse(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtService issuer = new JwtService(SECRET, 3600);
        JwtService verifier = new JwtService("another-secret-0123456789-0123456789-xyz", 3600);
        String token = issuer.issue(user()).token();

        assertThatThrownBy(() -> verifier.parse(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretIsRejected() {
        assertThatThrownBy(() -> new JwtService("too-short", 3600))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private UserAccount user() {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setEmail("ion@student.ro");
        user.setUsername("ion.popescu");
        user.setDisplayName("Ion Popescu");
        user.setPasswordHash("hash");
        user.setRole(Role.USER);
        return user;
    }
}
