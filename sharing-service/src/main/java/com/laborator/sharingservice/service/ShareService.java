package com.laborator.sharingservice.service;

import com.laborator.sharingservice.dto.CreateShareRequest;
import com.laborator.sharingservice.dto.ResolveShareResponse;
import com.laborator.sharingservice.dto.ShareResponse;
import com.laborator.sharingservice.exception.ApiException;
import com.laborator.sharingservice.model.ShareLink;
import com.laborator.sharingservice.repository.ShareLinkRepository;
import com.laborator.sharingservice.security.ShareClaims;
import com.laborator.sharingservice.security.ShareTokenService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class ShareService {

    private final ShareLinkRepository repository;
    private final ShareTokenService tokenService;
    private final String frontendBaseUrl;

    public ShareService(ShareLinkRepository repository, ShareTokenService tokenService,
                        @Value("${app.frontend-base-url:http://localhost:4200}") String frontendBaseUrl) {
        this.repository = repository;
        this.tokenService = tokenService;
        this.frontendBaseUrl = frontendBaseUrl.endsWith("/")
                ? frontendBaseUrl.substring(0, frontendBaseUrl.length() - 1) : frontendBaseUrl;
    }

    @Transactional
    public ShareResponse create(UUID ownerId, CreateShareRequest request) {
        int hours = request.expiresInHours() == null ? 168 : request.expiresInHours();
        Instant expiresAt = Instant.now().plus(hours, ChronoUnit.HOURS);

        ShareLink share = new ShareLink();
        share.setResourceId(request.resourceId());
        share.setResourceType(request.resourceType());
        share.setOwnerId(ownerId);
        share.setPermission(request.permission());
        share.setExpiresAt(expiresAt);
        // The token contains the database id, so the row is inserted first.
        // A random placeholder keeps the unique token column safe for concurrent requests.
        share.setToken("tmp-" + UUID.randomUUID());
        share = repository.save(share);

        String token = tokenService.issue(share.getId(), share.getResourceId(),
                share.getResourceType(), share.getPermission(), ownerId, expiresAt);
        share.setToken(token);
        return ShareResponse.from(repository.save(share), frontendBaseUrl);
    }

    @Transactional(readOnly = true)
    public List<ShareResponse> list(UUID ownerId) {
        return repository.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                .map(share -> ShareResponse.from(share, frontendBaseUrl))
                .toList();
    }

    @Transactional
    public void delete(UUID ownerId, UUID shareId) {
        ShareLink share = repository.findById(shareId)
                .orElseThrow(() -> ApiException.notFound("Linkul de partajare nu există."));
        if (!share.getOwnerId().equals(ownerId)) {
            throw ApiException.forbidden("Nu poți șterge acest link.");
        }
        repository.delete(share);
    }

    @Transactional(readOnly = true)
    public ResolveShareResponse resolve(String token) {
        ShareClaims claims = tokenService.parse(token)
                .orElseThrow(() -> ApiException.notFound("Linkul de partajare este invalid sau expirat."));
        ShareLink share = repository.findByToken(token)
                .orElseThrow(() -> ApiException.notFound("Linkul de partajare a fost revocat."));
        if (share.getExpiresAt() != null && share.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.notFound("Linkul de partajare a expirat.");
        }
        return new ResolveShareResponse(claims.resourceId(), claims.resourceType(),
                claims.permission(), claims.ownerId(), claims.expiresAt());
    }
}
