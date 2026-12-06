package com.laborator.metadataservice.service;

import com.laborator.metadataservice.client.ContentClient;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.model.FileVersion;
import com.laborator.metadataservice.repository.FileVersionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContentCleanupServiceTest {

    private final FileVersionRepository versionRepository = Mockito.mock(FileVersionRepository.class);
    private final ContentClient contentClient = Mockito.mock(ContentClient.class);
    private final ContentCleanupService service = new ContentCleanupService(versionRepository, contentClient);

    @Test
    void collectsCurrentAndHistoricalContentIds() {
        UUID fileId = UUID.randomUUID();
        UUID current = UUID.randomUUID();
        UUID old = UUID.randomUUID();
        FileEntry file = new FileEntry();
        file.setId(fileId);
        file.setContentId(current);
        FileVersion version = new FileVersion();
        version.setContentId(old);
        when(versionRepository.findByFileIdOrderByVersionNumberDesc(fileId)).thenReturn(List.of(version));

        Set<UUID> ids = service.collect(List.of(file));

        assertThat(ids).containsExactlyInAnyOrder(current, old);
    }

    @Test
    void deleteContinuesWhenOneContentFails() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        doThrow(new RuntimeException("storage down")).when(contentClient).delete(first);

        service.delete(Set.of(first, second));

        verify(contentClient).delete(first);
        verify(contentClient).delete(second);
    }
}
