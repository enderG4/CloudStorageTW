package com.laborator.metadataservice.client;

import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

public interface ContentClient {

    ContentInfo upload(MultipartFile file, UUID ownerId);

    ContentStream download(UUID contentId);

    void delete(UUID contentId);
}
