package com.laborator.metadataservice.security;

import java.util.UUID;

public record ShareClaims(
        UUID shareId,
        UUID resourceId,
        String resourceType,
        String permission,
        UUID ownerId
) {
    public boolean canEdit() {
        return "EDIT".equals(permission);
    }
}
