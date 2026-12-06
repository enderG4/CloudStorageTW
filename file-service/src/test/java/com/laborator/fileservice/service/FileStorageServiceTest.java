package com.laborator.fileservice.service;

import com.laborator.fileservice.dto.ContentResponse;
import com.laborator.fileservice.exception.ApiException;
import com.laborator.fileservice.model.StoredObject;
import com.laborator.fileservice.repository.StoredObjectRepository;
import com.laborator.fileservice.storage.FileSystemObjectStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileStorageServiceTest {

    @TempDir
    Path tempDir;

    private StoredObjectRepository repository;
    private FileStorageService service;
    private final UUID ownerId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        repository = mock(StoredObjectRepository.class);
        service = new FileStorageService(repository, new FileSystemObjectStorage(tempDir.toString()));
    }

    @Test
    void storesContentAndComputesChecksum() {
        when(repository.save(any(StoredObject.class))).thenAnswer(invocation -> invocation.getArgument(0));
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain",
                "continut".getBytes(StandardCharsets.UTF_8));

        ContentResponse response = service.store(file, ownerId);

        ArgumentCaptor<StoredObject> captor = ArgumentCaptor.forClass(StoredObject.class);
        verify(repository).save(captor.capture());
        StoredObject saved = captor.getValue();
        assertThat(saved.getObjectKey()).isEqualTo("contents/" + saved.getId());
        assertThat(saved.getSize()).isEqualTo(8);
        assertThat(saved.getOriginalFilename()).isEqualTo("notes.txt");
        assertThat(saved.getChecksum()).hasSize(64);
        assertThat(response.id()).isEqualTo(saved.getId());
        assertThat(java.nio.file.Files.exists(tempDir.resolve(saved.getObjectKey()))).isTrue();
    }

    @Test
    void readsStoredContent() throws Exception {
        StoredObject object = object(UUID.randomUUID());
        when(repository.findById(object.getId())).thenReturn(Optional.of(object));
        java.nio.file.Files.createDirectories(tempDir.resolve("contents"));
        java.nio.file.Files.writeString(tempDir.resolve(object.getObjectKey()), "hello");

        try (InputStream input = service.open(object.getId())) {
            assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
        }
    }

    @Test
    void rejectsMissingContent() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.require(id)).isInstanceOf(ApiException.class)
                .hasMessageContaining("nu există");
    }

    @Test
    void rejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);

        assertThatThrownBy(() -> service.store(empty, ownerId)).isInstanceOf(ApiException.class)
                .hasMessageContaining("gol");
    }

    @Test
    void deletesObjectAndMetadata() {
        StoredObject object = object(UUID.randomUUID());
        when(repository.findById(object.getId())).thenReturn(Optional.of(object));

        service.delete(object.getId());

        verify(repository).delete(object);
    }

    private StoredObject object(UUID id) {
        StoredObject object = new StoredObject();
        object.setId(id);
        object.setObjectKey("contents/" + id);
        object.setOriginalFilename("test.txt");
        object.setContentType("text/plain");
        object.setSize(5);
        object.setChecksum("abc");
        object.setOwnerId(ownerId);
        return object;
    }
}
