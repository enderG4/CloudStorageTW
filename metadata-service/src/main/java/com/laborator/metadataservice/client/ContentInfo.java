package com.laborator.metadataservice.client;

import java.util.UUID;

public record ContentInfo(
        UUID id,
        String originalFilename,
        String contentType,
        long size,
        String checksum
) {
}
