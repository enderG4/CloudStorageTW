package com.laborator.metadataservice.service;

import com.laborator.metadataservice.dto.CreateFolderRequest;
import com.laborator.metadataservice.dto.FolderListing;
import com.laborator.metadataservice.dto.FolderPathEntry;
import com.laborator.metadataservice.dto.MoveRequest;
import com.laborator.metadataservice.dto.RenameRequest;
import com.laborator.metadataservice.exception.ApiException;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.model.Folder;
import com.laborator.metadataservice.repository.FileEntryRepository;
import com.laborator.metadataservice.repository.FolderRepository;
import com.laborator.metadataservice.security.ShareClaims;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FolderServiceTest {

    private final FolderRepository folderRepository = Mockito.mock(FolderRepository.class);
    private final FileEntryRepository fileRepository = Mockito.mock(FileEntryRepository.class);
    private final AccessService accessService = Mockito.mock(AccessService.class);
    private final ContentCleanupService cleanupService = Mockito.mock(ContentCleanupService.class);
    private final FolderService service = new FolderService(folderRepository, fileRepository,
            accessService, cleanupService);
    private final UUID owner = UUID.randomUUID();

    @Test
    void listsRootWithFoldersAndFiles() {
        Folder folder = folder("Docs", null, owner);
        FileEntry file = file("notes.txt", owner, null);
        when(folderRepository.findByOwnerIdAndParentIdIsNullAndDeletedAtIsNullOrderByNameAsc(owner))
                .thenReturn(List.of(folder));
        when(fileRepository.findByOwnerIdAndFolderIdIsNullAndDeletedAtIsNullOrderByNameAsc(owner))
                .thenReturn(List.of(file));

        FolderListing listing = service.list(owner, null, null);

        assertThat(listing.folderName()).isEqualTo("My Drive");
        assertThat(listing.folders()).hasSize(1);
        assertThat(listing.files()).hasSize(1);
    }

    @Test
    void rejectsRootListingThroughShareToken() {
        assertThatThrownBy(() -> service.list(owner, null, "share-token"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);
    }

    @Test
    void listsSharedFolderByOwner() {
        Folder parent = folder("Shared", null, owner);
        when(accessService.readableFolder(parent.getId(), owner, "token")).thenReturn(parent);
        when(folderRepository.findByOwnerIdAndParentIdAndDeletedAtIsNullOrderByNameAsc(owner, parent.getId()))
                .thenReturn(List.of());
        when(fileRepository.findByOwnerIdAndFolderIdAndDeletedAtIsNullOrderByNameAsc(owner, parent.getId()))
                .thenReturn(List.of());

        FolderListing listing = service.list(owner, parent.getId(), "token");

        assertThat(listing.folderName()).isEqualTo("Shared");
    }

    @Test
    void createsFolderAtRoot() {
        when(folderRepository.save(any(Folder.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.create(owner, new CreateFolderRequest("Docs", null), null);

        assertThat(response.name()).isEqualTo("Docs");
        assertThat(response.parentId()).isNull();
    }

    @Test
    void createsFolderInsideSharedFolder() {
        UUID parentId = UUID.randomUUID();
        Folder parent = folder("Shared", null, owner);
        parent.setId(parentId);
        when(accessService.writableFolder(parentId, owner, "token")).thenReturn(parent);
        when(folderRepository.save(any(Folder.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.create(owner, new CreateFolderRequest("Sub", parentId), "token");

        assertThat(response.parentId()).isEqualTo(parentId);
    }

    @Test
    void renamesFolder() {
        Folder folder = folder("Old", null, owner);
        when(accessService.writableFolder(folder.getId(), owner, null)).thenReturn(folder);
        when(folderRepository.save(folder)).thenReturn(folder);

        var response = service.rename(owner, folder.getId(), new RenameRequest("New"), null);

        assertThat(response.name()).isEqualTo("New");
    }

    @Test
    void movesFolder() {
        Folder folder = folder("Docs", null, owner);
        Folder target = folder("Archive", null, owner);
        when(accessService.writableFolder(folder.getId(), owner, null)).thenReturn(folder);
        when(accessService.writableFolder(target.getId(), owner, null)).thenReturn(target);
        when(accessService.isDescendant(target.getId(), folder.getId())).thenReturn(false);
        when(folderRepository.save(folder)).thenReturn(folder);

        var response = service.move(owner, folder.getId(), new MoveRequest(target.getId()), null);

        assertThat(response.parentId()).isEqualTo(target.getId());
    }

    @Test
    void rejectsMovingFolderIntoItself() {
        Folder folder = folder("Docs", null, owner);
        when(accessService.writableFolder(folder.getId(), owner, null)).thenReturn(folder);
        when(accessService.writableFolder(folder.getId(), owner, null)).thenReturn(folder);

        assertThatThrownBy(() -> service.move(owner, folder.getId(),
                new MoveRequest(folder.getId()), null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("interiorul");
    }

    @Test
    void rejectsMovingToAnotherOwner() {
        Folder folder = folder("Docs", null, owner);
        Folder target = folder("Other", null, UUID.randomUUID());
        when(accessService.writableFolder(folder.getId(), owner, null)).thenReturn(folder);
        when(accessService.writableFolder(target.getId(), owner, null)).thenReturn(target);

        assertThatThrownBy(() -> service.move(owner, folder.getId(),
                new MoveRequest(target.getId()), null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("alt spațiu");
    }

    @Test
    void softDeletesFolder() {
        Folder folder = folder("Docs", null, owner);
        when(accessService.writableFolder(folder.getId(), owner, null)).thenReturn(folder);

        service.delete(owner, folder.getId(), null);

        assertThat(folder.getDeletedAt()).isNotNull();
        verify(folderRepository).save(folder);
    }

    @Test
    void restoreMovesOrphanToRoot() {
        Folder folder = folder("Docs", null, owner);
        Folder parent = folder("Parent", null, owner);
        parent.setDeletedAt(Instant.now());
        folder.setParentId(parent.getId());
        folder.setDeletedAt(Instant.now());
        when(folderRepository.findById(folder.getId())).thenReturn(Optional.of(folder));
        when(folderRepository.findById(parent.getId())).thenReturn(Optional.of(parent));
        when(folderRepository.save(folder)).thenReturn(folder);

        var response = service.restore(owner, folder.getId());

        assertThat(response.parentId()).isNull();
        assertThat(folder.getDeletedAt()).isNull();
    }

    @Test
    void restoreRejectsActiveFolder() {
        Folder folder = folder("Docs", null, owner);
        when(folderRepository.findById(folder.getId())).thenReturn(Optional.of(folder));

        assertThatThrownBy(() -> service.restore(owner, folder.getId()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("coș");
    }

    @Test
    void purgeDeletesDescendantFilesAndContent() {
        Folder folder = folder("Docs", null, owner);
        folder.setDeletedAt(Instant.now());
        FileEntry file = file("notes.txt", owner, folder.getId());
        when(folderRepository.findById(folder.getId())).thenReturn(Optional.of(folder));
        when(fileRepository.findByFolderId(folder.getId())).thenReturn(List.of(file));
        when(folderRepository.findByParentId(folder.getId())).thenReturn(List.of());
        Set<UUID> contentIds = Set.of(file.getContentId());
        when(cleanupService.collect(List.of(file))).thenReturn(contentIds);

        service.purge(owner, folder.getId());

        verify(folderRepository).delete(folder);
        verify(cleanupService).delete(contentIds);
    }

    @Test
    void purgeRejectsFolderNotInTrash() {
        Folder folder = folder("Docs", null, owner);
        when(folderRepository.findById(folder.getId())).thenReturn(Optional.of(folder));

        assertThatThrownBy(() -> service.purge(owner, folder.getId()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("coș");
    }

    @Test
    void buildsPathFromRoot() {
        Folder root = folder("Root", null, owner);
        Folder child = folder("Child", root.getId(), owner);
        when(accessService.readableFolder(child.getId(), owner, null)).thenReturn(child);
        when(accessService.claims(null)).thenReturn(null);
        when(folderRepository.findById(child.getId())).thenReturn(Optional.of(child));
        when(folderRepository.findById(root.getId())).thenReturn(Optional.of(root));

        List<FolderPathEntry> path = service.path(owner, child.getId(), null);

        assertThat(path).extracting(FolderPathEntry::name).containsExactly("Root", "Child");
    }

    @Test
    void pathStopsAtSharedFolder() {
        Folder root = folder("Root", null, owner);
        Folder child = folder("Shared", root.getId(), owner);
        UUID otherUser = UUID.randomUUID();
        ShareClaims claims = new ShareClaims(UUID.randomUUID(), child.getId(), "FOLDER", "VIEW", owner);
        when(accessService.readableFolder(child.getId(), otherUser, "token")).thenReturn(child);
        when(accessService.claims("token")).thenReturn(claims);
        when(folderRepository.findById(child.getId())).thenReturn(Optional.of(child));

        List<FolderPathEntry> path = service.path(otherUser, child.getId(), "token");

        assertThat(path).extracting(FolderPathEntry::name).containsExactly("Shared");
    }

    private Folder folder(String name, UUID parentId, UUID ownerId) {
        Folder folder = new Folder();
        folder.setId(UUID.randomUUID());
        folder.setName(name);
        folder.setParentId(parentId);
        folder.setOwnerId(ownerId);
        return folder;
    }

    private FileEntry file(String name, UUID ownerId, UUID folderId) {
        FileEntry file = new FileEntry();
        file.setId(UUID.randomUUID());
        file.setName(name);
        file.setOwnerId(ownerId);
        file.setCreatedBy(ownerId);
        file.setFolderId(folderId);
        file.setContentId(UUID.randomUUID());
        file.setContentType("text/plain");
        file.setSize(1);
        file.setChecksum("checksum");
        return file;
    }
}
