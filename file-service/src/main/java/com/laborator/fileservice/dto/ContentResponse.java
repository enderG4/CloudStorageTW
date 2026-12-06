package com.laborator.fileservice.dto;

import com.laborator.fileservice.model.StoredObject;

import java.util.UUID;

public record ContentResponse(
        UUID id,
        String originalFilename,
        String contentType,
        long size,
        String checksum
) {
    public static ContentResponse from(StoredObject object) {
        return new ContentResponse(
                object.getId(),
                object.getOriginalFilename(),
                object.getContentType(),
                object.getSize(),
                object.getChecksum()
        );
    }
}
