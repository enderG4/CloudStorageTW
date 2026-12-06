package com.laborator.sharingservice.controller;

import com.laborator.sharingservice.dto.CreateShareRequest;
import com.laborator.sharingservice.dto.ResolveShareResponse;
import com.laborator.sharingservice.dto.ShareResponse;
import com.laborator.sharingservice.service.ShareService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/shares")
public class ShareController {

    private final ShareService shareService;

    public ShareController(ShareService shareService) {
        this.shareService = shareService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ShareResponse create(@RequestHeader("X-User-Id") UUID ownerId,
                                @Valid @RequestBody CreateShareRequest request) {
        return shareService.create(ownerId, request);
    }

    @GetMapping
    public List<ShareResponse> list(@RequestHeader("X-User-Id") UUID ownerId) {
        return shareService.list(ownerId);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader("X-User-Id") UUID ownerId, @PathVariable UUID id) {
        shareService.delete(ownerId, id);
    }

    @GetMapping("/resolve/{token}")
    public ResolveShareResponse resolve(@PathVariable String token) {
        return shareService.resolve(token);
    }
}
