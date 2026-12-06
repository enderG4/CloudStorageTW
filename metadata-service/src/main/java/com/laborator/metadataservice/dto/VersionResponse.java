package com.laborator.metadataservice.dto;

import com.laborator.metadataservice.model.FileVersion;

import java.time.Instant;

public record VersionResponse(
        int versionNumber,
        String contentType,
        long size,
        String checksum,
        Instant createdAt,
        boolean current
) {
    public static VersionResponse from(FileVersion version, boolean current) {
        return new VersionResponse(version.getVersionNumber(), version.getContentType(),
                version.getSize(), version.getChecksum(), version.getCreatedAt(), current);
    }
}
