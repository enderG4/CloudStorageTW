package com.laborator.metadataservice.dto;

import java.util.List;
import java.util.UUID;

public record FolderListing(
        UUID folderId,
        String folderName,
        List<FolderResponse> folders,
        List<FileResponse> files
) {
}
