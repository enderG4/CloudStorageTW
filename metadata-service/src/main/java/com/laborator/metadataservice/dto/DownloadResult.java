package com.laborator.metadataservice.dto;

import java.io.InputStream;

public record DownloadResult(
        InputStream input,
        String filename,
        String contentType,
        long size,
        String checksum
) {
}
