package com.laborator.metadataservice.controller;

import com.laborator.metadataservice.dto.CreateFolderRequest;
import com.laborator.metadataservice.dto.FolderListing;
import com.laborator.metadataservice.dto.FolderPathEntry;
import com.laborator.metadataservice.dto.FolderResponse;
import com.laborator.metadataservice.dto.MoveRequest;
import com.laborator.metadataservice.dto.RenameRequest;
import com.laborator.metadataservice.service.FolderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/folders")
public class FolderController {

    private final FolderService folderService;

    public FolderController(FolderService folderService) {
        this.folderService = folderService;
    }

    @GetMapping
    public FolderListing list(@RequestHeader("X-User-Id") UUID userId,
                              @RequestParam(required = false) UUID parentId,
                              @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return folderService.list(userId, parentId, shareToken);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FolderResponse create(@RequestHeader("X-User-Id") UUID userId,
                                 @Valid @RequestBody CreateFolderRequest request,
                                 @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return folderService.create(userId, request, shareToken);
    }

    @GetMapping("/{id}")
    public FolderResponse get(@RequestHeader("X-User-Id") UUID userId,
                              @PathVariable UUID id,
                              @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return folderService.get(userId, id, shareToken);
    }

    @PatchMapping("/{id}")
    public FolderResponse rename(@RequestHeader("X-User-Id") UUID userId,
                                 @PathVariable UUID id,
                                 @Valid @RequestBody RenameRequest request,
                                 @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return folderService.rename(userId, id, request, shareToken);
    }

    @PatchMapping("/{id}/move")
    public FolderResponse move(@RequestHeader("X-User-Id") UUID userId,
                               @PathVariable UUID id,
                               @RequestBody MoveRequest request,
                               @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return folderService.move(userId, id, request, shareToken);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader("X-User-Id") UUID userId,
                       @PathVariable UUID id,
                       @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        folderService.delete(userId, id, shareToken);
    }

    @PostMapping("/{id}/restore")
    public FolderResponse restore(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) {
        return folderService.restore(userId, id);
    }

    @DeleteMapping("/{id}/purge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void purge(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) {
        folderService.purge(userId, id);
    }

    @GetMapping("/{id}/path")
    public List<FolderPathEntry> path(@RequestHeader("X-User-Id") UUID userId,
                                      @PathVariable UUID id,
                                      @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return folderService.path(userId, id, shareToken);
    }
}
