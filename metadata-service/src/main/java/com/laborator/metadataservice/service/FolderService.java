package com.laborator.metadataservice.service;

import com.laborator.metadataservice.dto.CreateFolderRequest;
import com.laborator.metadataservice.dto.FileResponse;
import com.laborator.metadataservice.dto.FolderListing;
import com.laborator.metadataservice.dto.FolderPathEntry;
import com.laborator.metadataservice.dto.FolderResponse;
import com.laborator.metadataservice.dto.MoveRequest;
import com.laborator.metadataservice.dto.RenameRequest;
import com.laborator.metadataservice.exception.ApiException;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.model.Folder;
import com.laborator.metadataservice.repository.FileEntryRepository;
import com.laborator.metadataservice.repository.FolderRepository;
import com.laborator.metadataservice.security.ShareClaims;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class FolderService {

    private final FolderRepository folderRepository;
    private final FileEntryRepository fileRepository;
    private final AccessService accessService;
    private final ContentCleanupService cleanupService;

    public FolderService(FolderRepository folderRepository, FileEntryRepository fileRepository,
                         AccessService accessService, ContentCleanupService cleanupService) {
        this.folderRepository = folderRepository;
        this.fileRepository = fileRepository;
        this.accessService = accessService;
        this.cleanupService = cleanupService;
    }

    @Transactional(readOnly = true)
    public FolderListing list(UUID userId, UUID parentId, String shareToken) {
        UUID ownerId;
        String folderName;

        if (parentId == null) {
            requireOwnerContext(shareToken);
            ownerId = userId;
            folderName = "My Drive";
        } else {
            Folder folder = accessService.readableFolder(parentId, userId, shareToken);
            ownerId = folder.getOwnerId();
            folderName = folder.getName();
        }

        List<FolderResponse> folders = (parentId == null
                ? folderRepository.findByOwnerIdAndParentIdIsNullAndDeletedAtIsNullOrderByNameAsc(ownerId)
                : folderRepository.findByOwnerIdAndParentIdAndDeletedAtIsNullOrderByNameAsc(ownerId, parentId))
                .stream().map(FolderResponse::from).toList();
        List<FileResponse> files = (parentId == null
                ? fileRepository.findByOwnerIdAndFolderIdIsNullAndDeletedAtIsNullOrderByNameAsc(ownerId)
                : fileRepository.findByOwnerIdAndFolderIdAndDeletedAtIsNullOrderByNameAsc(ownerId, parentId))
                .stream().map(FileResponse::from).toList();

        return new FolderListing(parentId, folderName, folders, files);
    }

    @Transactional(readOnly = true)
    public FolderResponse get(UUID userId, UUID folderId, String shareToken) {
        return FolderResponse.from(accessService.readableFolder(folderId, userId, shareToken));
    }

    @Transactional
    public FolderResponse create(UUID userId, CreateFolderRequest request, String shareToken) {
        UUID ownerId;
        if (request.parentId() == null) {
            requireOwnerContext(shareToken);
            ownerId = userId;
        } else {
            ownerId = accessService.writableFolder(request.parentId(), userId, shareToken).getOwnerId();
        }

        Folder folder = new Folder();
        folder.setName(NameSanitizer.sanitize(request.name()));
        folder.setParentId(request.parentId());
        folder.setOwnerId(ownerId);
        return FolderResponse.from(folderRepository.save(folder));
    }

    @Transactional
    public FolderResponse rename(UUID userId, UUID folderId, RenameRequest request, String shareToken) {
        Folder folder = accessService.writableFolder(folderId, userId, shareToken);
        folder.setName(NameSanitizer.sanitize(request.name()));
        return FolderResponse.from(folderRepository.save(folder));
    }

    @Transactional
    public FolderResponse move(UUID userId, UUID folderId, MoveRequest request, String shareToken) {
        Folder folder = accessService.writableFolder(folderId, userId, shareToken);
        UUID targetId = request.parentId();

        if (targetId == null) {
            requireOwnerContext(shareToken);
            folder.setParentId(null);
        } else {
            Folder target = accessService.writableFolder(targetId, userId, shareToken);
            if (!target.getOwnerId().equals(folder.getOwnerId())) {
                throw ApiException.badRequest("Nu poți muta un folder în alt spațiu de stocare.");
            }
            if (target.getId().equals(folder.getId())
                    || accessService.isDescendant(target.getId(), folder.getId())) {
                throw ApiException.badRequest("Nu poți muta un folder în interiorul lui.");
            }
            folder.setParentId(target.getId());
        }
        return FolderResponse.from(folderRepository.save(folder));
    }

    @Transactional
    public void delete(UUID userId, UUID folderId, String shareToken) {
        Folder folder = accessService.writableFolder(folderId, userId, shareToken);
        folder.setDeletedAt(Instant.now());
        folderRepository.save(folder);
    }

    @Transactional
    public FolderResponse restore(UUID userId, UUID folderId) {
        Folder folder = folderRepository.findById(folderId)
                .orElseThrow(() -> ApiException.notFound("Folderul nu există."));
        if (!folder.getOwnerId().equals(userId)) {
            throw ApiException.forbidden("Doar proprietarul poate restaura folderul.");
        }
        if (folder.getDeletedAt() == null) {
            throw ApiException.badRequest("Folderul nu este în coș.");
        }
        if (folder.getParentId() != null) {
            Folder parent = folderRepository.findById(folder.getParentId()).orElse(null);
            if (parent == null || parent.getDeletedAt() != null) {
                folder.setParentId(null);
            }
        }
        folder.setDeletedAt(null);
        return FolderResponse.from(folderRepository.save(folder));
    }

    @Transactional
    public void purge(UUID userId, UUID folderId) {
        Folder folder = folderRepository.findById(folderId)
                .orElseThrow(() -> ApiException.notFound("Folderul nu există."));
        if (!folder.getOwnerId().equals(userId)) {
            throw ApiException.forbidden("Doar proprietarul poate șterge definitiv folderul.");
        }
        if (folder.getDeletedAt() == null) {
            throw ApiException.badRequest("Mută folderul în coș înainte de ștergerea definitivă.");
        }

        List<FileEntry> files = collectFiles(folder.getId());
        Set<UUID> contentIds = cleanupService.collect(files);
        folderRepository.delete(folder);
        cleanupService.delete(contentIds);
    }

    @Transactional(readOnly = true)
    public List<FolderPathEntry> path(UUID userId, UUID folderId, String shareToken) {
        Folder folder = accessService.readableFolder(folderId, userId, shareToken);
        ShareClaims claims = accessService.claims(shareToken);
        LinkedList<FolderPathEntry> path = new LinkedList<>();
        Set<UUID> visited = new HashSet<>();
        UUID current = folder.getId();

        while (current != null && visited.add(current)) {
            Folder item = folderRepository.findById(current).orElse(null);
            if (item == null) {
                break;
            }
            path.addFirst(new FolderPathEntry(item.getId(), item.getName()));
            if (claims != null && "FOLDER".equals(claims.resourceType())
                    && item.getId().equals(claims.resourceId())) {
                break;
            }
            current = item.getParentId();
        }
        return new ArrayList<>(path);
    }

    private List<FileEntry> collectFiles(UUID folderId) {
        List<FileEntry> files = new ArrayList<>(fileRepository.findByFolderId(folderId));
        for (Folder child : folderRepository.findByParentId(folderId)) {
            files.addAll(collectFiles(child.getId()));
        }
        return files;
    }

    private void requireOwnerContext(String shareToken) {
        if (shareToken != null && !shareToken.isBlank()) {
            throw ApiException.forbidden("Operațiunea nu este permisă prin link de partajare.");
        }
    }
}
