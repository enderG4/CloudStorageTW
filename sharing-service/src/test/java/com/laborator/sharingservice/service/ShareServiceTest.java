package com.laborator.sharingservice.service;

import com.laborator.sharingservice.dto.CreateShareRequest;
import com.laborator.sharingservice.dto.ResolveShareResponse;
import com.laborator.sharingservice.dto.ShareResponse;
import com.laborator.sharingservice.exception.ApiException;
import com.laborator.sharingservice.model.ShareLink;
import com.laborator.sharingservice.repository.ShareLinkRepository;
import com.laborator.sharingservice.security.ShareTokenService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShareServiceTest {

    private static final String SECRET = "test-secret-0123456789-0123456789-abcdef";

    private final ShareLinkRepository repository = Mockito.mock(ShareLinkRepository.class);
    private final ShareTokenService tokenService = new ShareTokenService(SECRET);
    private final ShareService service = new ShareService(repository, tokenService, "http://localhost:4200");
    private final UUID owner = UUID.randomUUID();

    @Test
    void createsShareWithTokenAndUrl() {
        UUID resourceId = UUID.randomUUID();
        when(repository.save(any(ShareLink.class))).thenAnswer(invocation -> {
            ShareLink share = invocation.getArgument(0);
            if (share.getId() == null) {
                share.setId(UUID.randomUUID());
            }
            return share;
        });

        ShareResponse response = service.create(owner,
                new CreateShareRequest(resourceId, "FILE", "VIEW", 24));

        assertThat(response.token()).isNotBlank();
        assertThat(response.url()).startsWith("http://localhost:4200/share/");
        assertThat(response.expiresAt()).isAfter(Instant.now());
        assertThat(tokenService.parse(response.token())).isPresent();
    }

    @Test
    void listsOwnShares() {
        ShareLink share = share("token-1");
        when(repository.findByOwnerIdOrderByCreatedAtDesc(owner)).thenReturn(List.of(share));

        List<ShareResponse> shares = service.list(owner);

        assertThat(shares).hasSize(1);
        assertThat(shares.get(0).url()).contains(shares.get(0).token());
    }

    @Test
    void deletesOwnShare() {
        ShareLink share = share("token-1");
        when(repository.findById(share.getId())).thenReturn(Optional.of(share));

        service.delete(owner, share.getId());

        verify(repository).delete(share);
    }

    @Test
    void cannotDeleteSomeoneElsesShare() {
        ShareLink share = share("token-1");
        when(repository.findById(share.getId())).thenReturn(Optional.of(share));

        assertThatThrownBy(() -> service.delete(UUID.randomUUID(), share.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);
    }

    @Test
    void resolvesValidToken() {
        ShareLink share = share("token-1");
        when(repository.findByToken(share.getToken())).thenReturn(Optional.of(share));

        ResolveShareResponse response = service.resolve(share.getToken());

        assertThat(response.resourceId()).isEqualTo(share.getResourceId());
        assertThat(response.permission()).isEqualTo("VIEW");
    }

    @Test
    void resolveRejectsRevokedToken() {
        when(repository.findByToken("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolve("missing")).isInstanceOf(ApiException.class);
    }

    private ShareLink share(String token) {
        UUID resourceId = UUID.randomUUID();
        Instant expiresAt = Instant.now().plusSeconds(3600);
        ShareLink share = new ShareLink();
        share.setId(UUID.randomUUID());
        share.setOwnerId(owner);
        share.setResourceId(resourceId);
        share.setResourceType("FILE");
        share.setPermission("VIEW");
        share.setExpiresAt(expiresAt);
        share.setToken(tokenService.issue(share.getId(), resourceId, "FILE", "VIEW", owner, expiresAt));
        return share;
    }
}
