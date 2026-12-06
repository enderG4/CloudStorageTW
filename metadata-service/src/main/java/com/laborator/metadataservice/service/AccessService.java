package com.laborator.metadataservice.service;

import com.laborator.metadataservice.exception.ApiException;
import com.laborator.metadataservice.model.FileEntry;
import com.laborator.metadataservice.model.Folder;
import com.laborator.metadataservice.repository.FileEntryRepository;
import com.laborator.metadataservice.repository.FolderRepository;
import com.laborator.metadataservice.security.ShareClaims;
import com.laborator.metadataservice.security.ShareTokenService;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Service
public class AccessService {

    private final FolderRepository folderRepository;
    private final FileEntryRepository fileRepository;
    private final ShareTokenService shareTokenService;

    public AccessService(FolderRepository folderRepository, FileEntryRepository fileRepository,
                         ShareTokenService shareTokenService) {
        this.folderRepository = folderRepository;
        this.fileRepository = fileRepository;
        this.shareTokenService = shareTokenService;
    }

    public ShareClaims claims(String shareToken) {
        return shareTokenService.parse(shareToken).orElse(null);
    }

    public Folder readableFolder(UUID folderId, UUID userId, String shareToken) {
        Folder folder = folderRepository.findById(folderId)
                .orElseThrow(() -> ApiException.notFound("Folderul nu există."));
        if (folder.getDeletedAt() != null) {
            throw ApiException.notFound("Folderul nu există.");
        }
        if (!canReadFolder(folder, userId, claims(shareToken))) {
            throw ApiException.forbidden("Nu ai acces la acest folder.");
        }
        return folder;
    }

    public Folder writableFolder(UUID folderId, UUID userId, String shareToken) {
        Folder folder = folderRepository.findById(folderId)
                .orElseThrow(() -> ApiException.notFound("Folderul nu există."));
        if (folder.getDeletedAt() != null) {
            throw ApiException.notFound("Folderul nu există.");
        }
        if (!canWriteFolder(folder, userId, claims(shareToken))) {
            throw ApiException.forbidden("Nu ai permisiune de modificare a acestui folder.");
        }
        return folder;
    }

    public FileEntry readableFile(UUID fileId, UUID userId, String shareToken) {
        FileEntry file = fileRepository.findById(fileId)
                .orElseThrow(() -> ApiException.notFound("Fișierul nu există."));
        if (file.getDeletedAt() != null) {
            throw ApiException.notFound("Fișierul nu există.");
        }
        if (!canReadFile(file, userId, claims(shareToken))) {
            throw ApiException.forbidden("Nu ai acces la acest fișier.");
        }
        return file;
    }

    public FileEntry writableFile(UUID fileId, UUID userId, String shareToken) {
        FileEntry file = fileRepository.findById(fileId)
                .orElseThrow(() -> ApiException.notFound("Fișierul nu există."));
        if (file.getDeletedAt() != null) {
            throw ApiException.notFound("Fișierul nu există.");
        }
        if (!canWriteFile(file, userId, claims(shareToken))) {
            throw ApiException.forbidden("Nu ai permisiune de modificare a acestui fișier.");
        }
        return file;
    }

    public boolean canReadFolder(Folder folder, UUID userId, ShareClaims claims) {
        if (folder.getOwnerId().equals(userId)) {
            return true;
        }
        if (claims == null || !claims.ownerId().equals(folder.getOwnerId())) {
            return false;
        }
        return "FOLDER".equals(claims.resourceType())
                && isDescendant(folder.getId(), claims.resourceId());
    }

    public boolean canWriteFolder(Folder folder, UUID userId, ShareClaims claims) {
        if (folder.getOwnerId().equals(userId)) {
            return true;
        }
        return claims != null && claims.canEdit() && canReadFolder(folder, userId, claims);
    }

    public boolean canReadFile(FileEntry file, UUID userId, ShareClaims claims) {
        if (file.getOwnerId().equals(userId)) {
            return true;
        }
        if (claims == null || !claims.ownerId().equals(file.getOwnerId())) {
            return false;
        }
        if ("FILE".equals(claims.resourceType())) {
            return claims.resourceId().equals(file.getId());
        }
        if ("FOLDER".equals(claims.resourceType())) {
            return file.getFolderId() != null && isDescendant(file.getFolderId(), claims.resourceId());
        }
        return false;
    }

    public boolean canWriteFile(FileEntry file, UUID userId, ShareClaims claims) {
        if (file.getOwnerId().equals(userId)) {
            return true;
        }
        return claims != null && claims.canEdit() && canReadFile(file, userId, claims);
    }

    public boolean isDescendant(UUID folderId, UUID ancestorId) {
        if (folderId == null || ancestorId == null) {
            return false;
        }
        UUID current = folderId;
        Set<UUID> visited = new HashSet<>();
        while (current != null && visited.add(current)) {
            if (current.equals(ancestorId)) {
                return true;
            }
            Folder folder = folderRepository.findById(current).orElse(null);
            if (folder == null || folder.getDeletedAt() != null) {
                return false;
            }
            current = folder.getParentId();
        }
        return false;
    }
}
