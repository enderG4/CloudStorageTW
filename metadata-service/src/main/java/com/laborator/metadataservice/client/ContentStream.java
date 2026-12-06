package com.laborator.metadataservice.client;

import java.io.InputStream;

public record ContentStream(
        InputStream input,
        String contentType,
        long size,
        String checksum
) {
}
