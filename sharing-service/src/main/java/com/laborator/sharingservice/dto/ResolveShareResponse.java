package com.laborator.sharingservice.dto;

import java.time.Instant;
import java.util.UUID;

public record ResolveShareResponse(
        UUID resourceId,
        String resourceType,
        String permission,
        UUID ownerId,
        Instant expiresAt
) {
}
