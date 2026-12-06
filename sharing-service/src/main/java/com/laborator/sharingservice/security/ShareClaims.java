package com.laborator.sharingservice.security;

import java.time.Instant;
import java.util.UUID;

public record ShareClaims(
        UUID shareId,
        UUID resourceId,
        String resourceType,
        String permission,
        UUID ownerId,
        Instant expiresAt
) {
}
