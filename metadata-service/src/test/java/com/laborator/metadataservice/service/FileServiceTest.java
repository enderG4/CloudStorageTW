package com.laborator.metadataservice.service;

import com.laborator.metadataservice.client.ContentClient;
import com.laborator.metadataservice.client.ContentInfo;
import com.laborator.metadataservice.client.ContentStream;
import com.laborator.metadataservice.dto.DownloadResult;
import com.laborator.metadataservice.dto.FileResponse;
import com.laborator.metadataservice.dto.MoveRequest;
import com.laborator.metadataservice.dto.RenameRequest;
import com.laborator.metadataservice.dto.VersionResponse;
import com.laborator.metadataservice.exception.ApiException;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.model.FileVersion;
import com.laborator.metadataservice.model.Folder;
import com.laborator.metadataservice.repository.FileEntryRepository;
import com.laborator.metadataservice.repository.FileVersionRepository;
import com.laborator.metadataservice.repository.FolderRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileServiceTest {

    private final FileEntryRepository fileRepository = Mockito.mock(FileEntryRepository.class);
    private final FileVersionRepository versionRepository = Mockito.mock(FileVersionRepository.class);
    private final FolderRepository folderRepository = Mockito.mock(FolderRepository.class);
    private final AccessService accessService = Mockito.mock(AccessService.class);
    private final ContentClient contentClient = Mockito.mock(ContentClient.class);
    private final ContentCleanupService cleanupService = Mockito.mock(ContentCleanupService.class);
    private final FileService service = new FileService(fileRepository, versionRepository,
            folderRepository, accessService, contentClient, cleanupService);
    private final UUID owner = UUID.randomUUID();
    private final UUID uploader = UUID.randomUUID();
    private final UUID contentId = UUID.randomUUID();

    @Test
    void uploadsNewFileAtRoot() {
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain",
                "salut".getBytes());
        when(contentClient.upload(file, uploader))
                .thenReturn(new ContentInfo(contentId, "notes.txt", "text/plain", 5, "checksum"));
        when(fileRepository.save(any(FileEntry.class))).thenAnswer(invocation -> {
            FileEntry entry = invocation.getArgument(0);
            if (entry.getId() == null) {
                entry.setId(UUID.randomUUID());
            }
            return entry;
        });

        FileResponse response = service.upload(uploader, file, null, "notes.txt", null);

        assertThat(response.name()).isEqualTo("notes.txt");
        assertThat(response.size()).isEqualTo(5);
        assertThat(response.currentVersion()).isEqualTo(1);
        assertThat(response.checksum()).isEqualTo("checksum");
        verify(versionRepository).save(any(FileVersion.class));
    }

    @Test
    void uploadsIntoSharedFolderOwnedBySomeoneElse() {
        UUID folderId = UUID.randomUUID();
        Folder folder = new Folder();
        folder.setId(folderId);
        folder.setOwnerId(owner);
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain",
                "salut".getBytes());
        when(accessService.writableFolder(folderId, uploader, "token")).thenReturn(folder);
        when(contentClient.upload(file, uploader))
                .thenReturn(new ContentInfo(contentId, "notes.txt", "text/plain", 5, "checksum"));
        when(fileRepository.save(any(FileEntry.class))).thenAnswer(invocation -> {
            FileEntry entry = invocation.getArgument(0);
            entry.setId(UUID.randomUUID());
            return entry;
        });

        service.upload(uploader, file, folderId, "notes.txt", "token");

        ArgumentCaptor<FileEntry> captor = ArgumentCaptor.forClass(FileEntry.class);
        verify(fileRepository).save(captor.capture());
        assertThat(captor.getValue().getOwnerId()).isEqualTo(owner);
        assertThat(captor.getValue().getCreatedBy()).isEqualTo(uploader);
    }

    @Test
    void rejectsRootUploadWithShareToken() {
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", new byte[]{1});

        assertThatThrownBy(() -> service.upload(uploader, file, null, "notes.txt", "token"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);
    }

    @Test
    void renamesFile() {
        FileEntry file = file();
        when(accessService.writableFile(file.getId(), owner, null)).thenReturn(file);
        when(fileRepository.save(file)).thenReturn(file);

        FileResponse response = service.rename(owner, file.getId(), new RenameRequest("new.txt"), null);

        assertThat(response.name()).isEqualTo("new.txt");
    }

    @Test
    void movesFileIntoFolder() {
        FileEntry file = file();
        Folder target = new Folder();
        target.setId(UUID.randomUUID());
        target.setOwnerId(owner);
        when(accessService.writableFile(file.getId(), owner, null)).thenReturn(file);
        when(accessService.writableFolder(target.getId(), owner, null)).thenReturn(target);
        when(fileRepository.save(file)).thenReturn(file);

        FileResponse response = service.move(owner, file.getId(), new MoveRequest(target.getId()), null);

        assertThat(response.folderId()).isEqualTo(target.getId());
    }

    @Test
    void rejectsMoveToAnotherOwner() {
        FileEntry file = file();
        Folder target = new Folder();
        target.setId(UUID.randomUUID());
        target.setOwnerId(UUID.randomUUID());
        when(accessService.writableFile(file.getId(), owner, null)).thenReturn(file);
        when(accessService.writableFolder(target.getId(), owner, null)).thenReturn(target);

        assertThatThrownBy(() -> service.move(owner, file.getId(), new MoveRequest(target.getId()), null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("alt spațiu");
    }

    @Test
    void softDeletesFile() {
        FileEntry file = file();
        when(accessService.writableFile(file.getId(), owner, null)).thenReturn(file);

        service.delete(owner, file.getId(), null);

        assertThat(file.getDeletedAt()).isNotNull();
        verify(fileRepository).save(file);
    }

    @Test
    void restoresFileToRootWhenFolderIsGone() {
        FileEntry file = file();
        file.setDeletedAt(Instant.now());
        file.setFolderId(UUID.randomUUID());
        when(fileRepository.findById(file.getId())).thenReturn(Optional.of(file));
        when(folderRepository.findById(file.getFolderId())).thenReturn(Optional.empty());
        when(fileRepository.save(file)).thenReturn(file);

        FileResponse response = service.restore(owner, file.getId());

        assertThat(response.folderId()).isNull();
        assertThat(file.getDeletedAt()).isNull();
    }

    @Test
    void purgeDeletesFileAndContent() {
        FileEntry file = file();
        file.setDeletedAt(Instant.now());
        Set<UUID> contentIds = Set.of(file.getContentId());
        when(fileRepository.findById(file.getId())).thenReturn(Optional.of(file));
        when(cleanupService.collect(List.of(file))).thenReturn(contentIds);

        service.purge(owner, file.getId());

        verify(fileRepository).delete(file);
        verify(cleanupService).delete(contentIds);
    }

    @Test
    void downloadsCurrentContent() {
        FileEntry file = file();
        when(accessService.readableFile(file.getId(), owner, null)).thenReturn(file);
        when(contentClient.download(file.getContentId()))
                .thenReturn(new ContentStream(new ByteArrayInputStream(new byte[]{1}),
                        "text/plain", 5, "checksum"));

        DownloadResult result = service.download(owner, file.getId(), null, null);

        assertThat(result.filename()).isEqualTo(file.getName());
        assertThat(result.size()).isEqualTo(5);
        assertThat(result.contentType()).isEqualTo("text/plain");
    }

    @Test
    void downloadsSpecificVersion() {
        FileEntry file = file();
        FileVersion version = version(file.getId(), 1, UUID.randomUUID());
        when(accessService.readableFile(file.getId(), owner, null)).thenReturn(file);
        when(versionRepository.findByFileIdAndVersionNumber(file.getId(), 1)).thenReturn(Optional.of(version));
        when(contentClient.download(version.getContentId()))
                .thenReturn(new ContentStream(new ByteArrayInputStream(new byte[]{1}),
                        "text/plain", 3, "old"));

        DownloadResult result = service.download(owner, file.getId(), 1, null);

        assertThat(result.size()).isEqualTo(3);
        assertThat(result.checksum()).isEqualTo("old");
    }

    @Test
    void listsVersionsWithCurrentFlag() {
        FileEntry file = file();
        file.setCurrentVersion(2);
        FileVersion v2 = version(file.getId(), 2, UUID.randomUUID());
        FileVersion v1 = version(file.getId(), 1, UUID.randomUUID());
        when(accessService.readableFile(file.getId(), owner, null)).thenReturn(file);
        when(versionRepository.findByFileIdOrderByVersionNumberDesc(file.getId()))
                .thenReturn(List.of(v2, v1));

        List<VersionResponse> versions = service.versions(owner, file.getId(), null);

        assertThat(versions).hasSize(2);
        assertThat(versions.get(0).current()).isTrue();
        assertThat(versions.get(1).current()).isFalse();
    }

    @Test
    void createsNextVersionAndUpdatesCurrentContent() {
        FileEntry file = file();
        UUID newContent = UUID.randomUUID();
        MockMultipartFile upload = new MockMultipartFile("file", "v2.txt", "text/plain",
                "v2".getBytes());
        when(accessService.writableFile(file.getId(), owner, null)).thenReturn(file);
        when(contentClient.upload(upload, owner))
                .thenReturn(new ContentInfo(newContent, "v2.txt", "text/plain", 2, "new-checksum"));
        when(versionRepository.findTopByFileIdOrderByVersionNumberDesc(file.getId()))
                .thenReturn(Optional.of(version(file.getId(), 1, file.getContentId())));
        when(fileRepository.save(file)).thenReturn(file);

        FileResponse response = service.newVersion(owner, file.getId(), upload, null);

        assertThat(response.currentVersion()).isEqualTo(2);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.checksum()).isEqualTo("new-checksum");
        verify(versionRepository, times(1)).save(any(FileVersion.class));
    }

    @Test
    void restoresOldVersionAsNewVersion() {
        FileEntry file = file();
        file.setCurrentVersion(2);
        UUID oldContent = UUID.randomUUID();
        FileVersion old = version(file.getId(), 1, oldContent);
        when(accessService.writableFile(file.getId(), owner, null)).thenReturn(file);
        when(versionRepository.findByFileIdAndVersionNumber(file.getId(), 1)).thenReturn(Optional.of(old));
        when(versionRepository.findTopByFileIdOrderByVersionNumberDesc(file.getId()))
                .thenReturn(Optional.of(version(file.getId(), 2, file.getContentId())));
        when(fileRepository.save(file)).thenReturn(file);

        FileResponse response = service.restoreVersion(owner, file.getId(), 1, null);

        assertThat(response.currentVersion()).isEqualTo(3);
        assertThat(file.getContentId()).isEqualTo(oldContent);
        verify(versionRepository).save(any(FileVersion.class));
    }

    @Test
    void restoreRejectsActiveFile() {
        FileEntry file = file();
        when(fileRepository.findById(file.getId())).thenReturn(Optional.of(file));

        assertThatThrownBy(() -> service.restore(owner, file.getId()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("coș");
    }

    private FileEntry file() {
        FileEntry file = new FileEntry();
        file.setId(UUID.randomUUID());
        file.setName("notes.txt");
        file.setOwnerId(owner);
        file.setCreatedBy(owner);
        file.setContentId(contentId);
        file.setContentType("text/plain");
        file.setSize(5);
        file.setChecksum("checksum");
        file.setCurrentVersion(1);
        return file;
    }

    private FileVersion version(UUID fileId, int number, UUID content) {
        FileVersion version = new FileVersion();
        version.setFileId(fileId);
        version.setVersionNumber(number);
        version.setContentId(content);
        version.setContentType("text/plain");
        version.setSize(5);
        version.setChecksum("checksum-" + number);
        version.setCreatedBy(owner);
        version.setCreatedAt(Instant.now());
        return version;
    }
}
