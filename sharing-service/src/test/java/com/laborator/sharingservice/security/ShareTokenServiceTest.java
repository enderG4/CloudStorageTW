package com.laborator.sharingservice.security;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ShareTokenServiceTest {

    private static final String SECRET = "test-secret-0123456789-0123456789-abcdef";

    private final ShareTokenService service = new ShareTokenService(SECRET);

    @Test
    void issuesAndParsesShareToken() {
        UUID shareId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        Instant expiresAt = Instant.now().plusSeconds(3600);

        String token = service.issue(shareId, resourceId, "FILE", "EDIT", ownerId, expiresAt);
        ShareClaims claims = service.parse(token).orElseThrow();

        assertThat(claims.shareId()).isEqualTo(shareId);
        assertThat(claims.resourceId()).isEqualTo(resourceId);
        assertThat(claims.resourceType()).isEqualTo("FILE");
        assertThat(claims.permission()).isEqualTo("EDIT");
        assertThat(claims.ownerId()).isEqualTo(ownerId);
    }

    @Test
    void rejectsExpiredAndForeignTokens() {
        String expired = service.issue(UUID.randomUUID(), UUID.randomUUID(), "FILE", "VIEW",
                UUID.randomUUID(), Instant.now().minusSeconds(60));
        assertThat(service.parse(expired)).isEmpty();

        String foreign = new ShareTokenService("another-secret-0123456789-0123456789-xyz")
                .issue(UUID.randomUUID(), UUID.randomUUID(), "FILE", "VIEW",
                        UUID.randomUUID(), Instant.now().plusSeconds(60));
        assertThat(service.parse(foreign)).isEmpty();
    }
}
