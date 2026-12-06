package com.laborator.metadataservice.service;

import com.laborator.metadataservice.dto.TrashResponse;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.model.Folder;
import com.laborator.metadataservice.repository.FileEntryRepository;
import com.laborator.metadataservice.repository.FolderRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class TrashServiceTest {

    private final FolderRepository folderRepository = Mockito.mock(FolderRepository.class);
    private final FileEntryRepository fileRepository = Mockito.mock(FileEntryRepository.class);
    private final TrashService service = new TrashService(folderRepository, fileRepository);

    @Test
    void listsDeletedFoldersAndFiles() {
        UUID owner = UUID.randomUUID();
        Folder folder = new Folder();
        folder.setId(UUID.randomUUID());
        folder.setName("Old");
        folder.setOwnerId(owner);
        folder.setDeletedAt(Instant.now());
        FileEntry file = new FileEntry();
        file.setId(UUID.randomUUID());
        file.setName("old.txt");
        file.setOwnerId(owner);
        file.setSize(10);
        file.setDeletedAt(Instant.now());
        when(folderRepository.findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(owner))
                .thenReturn(List.of(folder));
        when(fileRepository.findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(owner))
                .thenReturn(List.of(file));

        TrashResponse response = service.list(owner);

        assertThat(response.folders()).hasSize(1);
        assertThat(response.files()).hasSize(1);
        assertThat(response.files().get(0).size()).isEqualTo(10);
    }
}
