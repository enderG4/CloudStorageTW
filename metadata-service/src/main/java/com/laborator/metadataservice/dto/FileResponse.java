package com.laborator.metadataservice.dto;

import com.laborator.metadataservice.model.FileEntry;

import java.time.Instant;
import java.util.UUID;

public record FileResponse(
        UUID id,
        String name,
        UUID folderId,
        String contentType,
        long size,
        String checksum,
        int currentVersion,
        Instant createdAt,
        Instant updatedAt
) {
    public static FileResponse from(FileEntry file) {
        return new FileResponse(file.getId(), file.getName(), file.getFolderId(),
                file.getContentType(), file.getSize(), file.getChecksum(),
                file.getCurrentVersion(), file.getCreatedAt(), file.getUpdatedAt());
    }
}
