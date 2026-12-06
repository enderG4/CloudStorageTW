package com.laborator.fileservice.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileSystemObjectStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void storesReadsAndDeletesObjects() throws Exception {
        FileSystemObjectStorage storage = new FileSystemObjectStorage(tempDir.toString());
        byte[] content = "salut".getBytes(StandardCharsets.UTF_8);

        storage.put("a/b/test.txt", new ByteArrayInputStream(content), content.length, "text/plain");

        assertThat(Files.exists(tempDir.resolve("a/b/test.txt"))).isTrue();
        try (InputStream input = storage.get("a/b/test.txt")) {
            assertThat(input.readAllBytes()).isEqualTo(content);
        }

        storage.delete("a/b/test.txt");
        assertThat(Files.exists(tempDir.resolve("a/b/test.txt"))).isFalse();
    }

    @Test
    void rejectsPathTraversal() {
        FileSystemObjectStorage storage = new FileSystemObjectStorage(tempDir.toString());

        assertThatThrownBy(() -> storage.put("../escape.txt",
                new ByteArrayInputStream(new byte[]{1}), 1, "text/plain"))
                .isInstanceOf(StorageException.class);
    }
}
