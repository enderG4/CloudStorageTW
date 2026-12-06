package com.laborator.sharingservice.dto;

import com.laborator.sharingservice.model.ShareLink;

import java.time.Instant;
import java.util.UUID;

public record ShareResponse(
        UUID id,
        String url,
        String token,
        UUID resourceId,
        String resourceType,
        String permission,
        Instant createdAt,
        Instant expiresAt
) {
    public static ShareResponse from(ShareLink share, String baseUrl) {
        return new ShareResponse(share.getId(), baseUrl + "/share/" + share.getToken(),
                share.getToken(), share.getResourceId(), share.getResourceType(),
                share.getPermission(), share.getCreatedAt(), share.getExpiresAt());
    }
}
