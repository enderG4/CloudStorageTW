package com.laborator.metadataservice.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TrashResponse(
        List<TrashFolder> folders,
        List<TrashFile> files
) {
    public record TrashFolder(UUID id, String name, UUID parentId, Instant deletedAt) {
    }

    public record TrashFile(UUID id, String name, UUID folderId, long size, Instant deletedAt) {
    }
}
