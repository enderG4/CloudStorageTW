package com.laborator.metadataservice.service;

import com.laborator.metadataservice.client.ContentClient;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.repository.FileVersionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

@Service
public class ContentCleanupService {

    private static final Logger log = LoggerFactory.getLogger(ContentCleanupService.class);

    private final FileVersionRepository versionRepository;
    private final ContentClient contentClient;

    public ContentCleanupService(FileVersionRepository versionRepository, ContentClient contentClient) {
        this.versionRepository = versionRepository;
        this.contentClient = contentClient;
    }

    public Set<UUID> collect(Collection<FileEntry> files) {
        Set<UUID> contentIds = new LinkedHashSet<>();
        for (FileEntry file : files) {
            contentIds.add(file.getContentId());
            versionRepository.findByFileIdOrderByVersionNumberDesc(file.getId())
                    .forEach(version -> contentIds.add(version.getContentId()));
        }
        return contentIds;
    }

    public void delete(Set<UUID> contentIds) {
        for (UUID contentId : contentIds) {
            try {
                contentClient.delete(contentId);
            } catch (RuntimeException e) {
                log.warn("Could not delete content {}: {}", contentId, e.getMessage());
            }
        }
    }
}
