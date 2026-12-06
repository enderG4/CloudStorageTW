package com.laborator.metadataservice.service;

import com.laborator.metadataservice.exception.ApiException;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.model.Folder;
import com.laborator.metadataservice.repository.FileEntryRepository;
import com.laborator.metadataservice.repository.FolderRepository;
import com.laborator.metadataservice.security.ShareClaims;
import com.laborator.metadataservice.security.ShareTokenService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

class AccessServiceTest {

    private static final String SECRET = "test-secret-0123456789-0123456789-abcdef";

    private FolderRepository folderRepository;
    private FileEntryRepository fileRepository;
    private AccessService accessService;
    private final UUID owner = UUID.randomUUID();
    private final UUID otherUser = UUID.randomUUID();

    private Folder root;
    private Folder child;
    private Folder grandChild;
    private FileEntry file;

    @BeforeEach
    void setUp() {
        folderRepository = Mockito.mock(FolderRepository.class);
        fileRepository = Mockito.mock(FileEntryRepository.class);
        accessService = new AccessService(folderRepository, fileRepository, new ShareTokenService(SECRET));

        root = folder("Root", null, owner);
        child = folder("Child", root.getId(), owner);
        grandChild = folder("Grandchild", child.getId(), owner);
        file = file("notes.txt", child.getId(), owner);

        when(folderRepository.findById(root.getId())).thenReturn(Optional.of(root));
        when(folderRepository.findById(child.getId())).thenReturn(Optional.of(child));
        when(folderRepository.findById(grandChild.getId())).thenReturn(Optional.of(grandChild));
    }

    @Test
    void ownerCanReadAndWriteEverything() {
        assertThat(accessService.canReadFolder(grandChild, owner, null)).isTrue();
        assertThat(accessService.canWriteFolder(grandChild, owner, null)).isTrue();
        assertThat(accessService.canReadFile(file, owner, null)).isTrue();
        assertThat(accessService.canWriteFile(file, owner, null)).isTrue();
    }

    @Test
    void folderShareGrantsAccessToDescendants() {
        ShareClaims claims = shareClaims(root.getId(), "FOLDER", "VIEW", owner);

        assertThat(accessService.canReadFolder(grandChild, otherUser, claims)).isTrue();
        assertThat(accessService.canReadFile(file, otherUser, claims)).isTrue();
        assertThat(accessService.canWriteFile(file, otherUser, claims)).isFalse();
    }

    @Test
    void editShareGrantsWriteAccess() {
        ShareClaims claims = shareClaims(child.getId(), "FOLDER", "EDIT", owner);

        assertThat(accessService.canWriteFolder(grandChild, otherUser, claims)).isTrue();
        assertThat(accessService.canWriteFile(file, otherUser, claims)).isTrue();
    }

    @Test
    void fileShareDoesNotGrantFolderAccess() {
        ShareClaims claims = shareClaims(file.getId(), "FILE", "VIEW", owner);

        assertThat(accessService.canReadFile(file, otherUser, claims)).isTrue();
        assertThat(accessService.canReadFolder(child, otherUser, claims)).isFalse();
    }

    @Test
    void shareFromAnotherOwnerIsRejected() {
        ShareClaims claims = shareClaims(root.getId(), "FOLDER", "VIEW", UUID.randomUUID());

        assertThat(accessService.canReadFile(file, otherUser, claims)).isFalse();
    }

    @Test
    void deletedAncestorBlocksSharedAccess() {
        child.setDeletedAt(Instant.now());
        ShareClaims claims = shareClaims(root.getId(), "FOLDER", "VIEW", owner);

        assertThat(accessService.canReadFolder(grandChild, otherUser, claims)).isFalse();
        assertThat(accessService.canReadFile(file, otherUser, claims)).isFalse();
    }

    @Test
    void readableFolderThrowsNotFoundForMissingFolder() {
        UUID missing = UUID.randomUUID();
        when(folderRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accessService.readableFolder(missing, owner, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(404);
    }

    @Test
    void readableFileThrowsForbiddenForOtherUser() {
        when(fileRepository.findById(file.getId())).thenReturn(Optional.of(file));

        assertThatThrownBy(() -> accessService.readableFile(file.getId(), otherUser, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);
    }

    @Test
    void descendantCheckHandlesCyclesAndRoots() {
        assertThat(accessService.isDescendant(grandChild.getId(), root.getId())).isTrue();
        assertThat(accessService.isDescendant(root.getId(), grandChild.getId())).isFalse();
        assertThat(accessService.isDescendant(root.getId(), root.getId())).isTrue();
        assertThat(accessService.isDescendant(null, root.getId())).isFalse();
    }

    private ShareClaims shareClaims(UUID resourceId, String type, String permission, UUID ownerId) {
        String token = Jwts.builder()
                .subject(ownerId.toString())
                .claim("typ", "share")
                .claim("sid", UUID.randomUUID().toString())
                .claim("rid", resourceId.toString())
                .claim("rt", type)
                .claim("perm", permission)
                .claim("owner", ownerId.toString())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        return accessService.claims(token);
    }

    private Folder folder(String name, UUID parentId, UUID ownerId) {
        Folder folder = new Folder();
        folder.setId(UUID.randomUUID());
        folder.setName(name);
        folder.setParentId(parentId);
        folder.setOwnerId(ownerId);
        return folder;
    }

    private FileEntry file(String name, UUID folderId, UUID ownerId) {
        FileEntry entry = new FileEntry();
        entry.setId(UUID.randomUUID());
        entry.setName(name);
        entry.setFolderId(folderId);
        entry.setOwnerId(ownerId);
        entry.setCreatedBy(ownerId);
        entry.setContentId(UUID.randomUUID());
        entry.setContentType("text/plain");
        entry.setSize(5);
        entry.setChecksum("checksum");
        return entry;
    }
}
