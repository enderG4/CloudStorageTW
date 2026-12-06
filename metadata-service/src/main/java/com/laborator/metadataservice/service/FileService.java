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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class FileService {

    private final FileEntryRepository fileRepository;
    private final FileVersionRepository versionRepository;
    private final FolderRepository folderRepository;
    private final AccessService accessService;
    private final ContentClient contentClient;
    private final ContentCleanupService cleanupService;

    public FileService(FileEntryRepository fileRepository, FileVersionRepository versionRepository,
                       FolderRepository folderRepository, AccessService accessService,
                       ContentClient contentClient,
                       ContentCleanupService cleanupService) {
        this.fileRepository = fileRepository;
        this.versionRepository = versionRepository;
        this.folderRepository = folderRepository;
        this.accessService = accessService;
        this.contentClient = contentClient;
        this.cleanupService = cleanupService;
    }

    @Transactional
    public FileResponse upload(UUID userId, MultipartFile file, UUID folderId, String name,
                               String shareToken) {
        UUID ownerId;
        if (folderId == null) {
            requireOwnerContext(shareToken);
            ownerId = userId;
        } else {
            ownerId = accessService.writableFolder(folderId, userId, shareToken).getOwnerId();
        }

        ContentInfo content = contentClient.upload(file, userId);
        try {
            FileEntry entry = new FileEntry();
            entry.setName(NameSanitizer.sanitize(name != null ? name : content.originalFilename()));
            entry.setFolderId(folderId);
            entry.setOwnerId(ownerId);
            entry.setCreatedBy(userId);
            entry.setContentId(content.id());
            entry.setContentType(normalizeContentType(content.contentType()));
            entry.setSize(content.size());
            entry.setChecksum(content.checksum());
            entry.setCurrentVersion(1);

            FileEntry saved = fileRepository.save(entry);
            versionRepository.save(newVersion(saved, 1, content, userId));
            return FileResponse.from(saved);
        } catch (RuntimeException e) {
            contentClient.delete(content.id());
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public FileResponse get(UUID userId, UUID fileId, String shareToken) {
        return FileResponse.from(accessService.readableFile(fileId, userId, shareToken));
    }

    @Transactional
    public FileResponse rename(UUID userId, UUID fileId, RenameRequest request, String shareToken) {
        FileEntry file = accessService.writableFile(fileId, userId, shareToken);
        file.setName(NameSanitizer.sanitize(request.name()));
        return FileResponse.from(fileRepository.save(file));
    }

    @Transactional
    public FileResponse move(UUID userId, UUID fileId, MoveRequest request, String shareToken) {
        FileEntry file = accessService.writableFile(fileId, userId, shareToken);
        UUID targetId = request.parentId();

        if (targetId == null) {
            requireOwnerContext(shareToken);
            file.setFolderId(null);
        } else {
            Folder target = accessService.writableFolder(targetId, userId, shareToken);
            if (!target.getOwnerId().equals(file.getOwnerId())) {
                throw ApiException.badRequest("Nu poți muta fișierul în alt spațiu de stocare.");
            }
            file.setFolderId(target.getId());
        }
        return FileResponse.from(fileRepository.save(file));
    }

    @Transactional
    public void delete(UUID userId, UUID fileId, String shareToken) {
        FileEntry file = accessService.writableFile(fileId, userId, shareToken);
        file.setDeletedAt(Instant.now());
        fileRepository.save(file);
    }

    @Transactional
    public FileResponse restore(UUID userId, UUID fileId) {
        FileEntry file = fileRepository.findById(fileId)
                .orElseThrow(() -> ApiException.notFound("Fișierul nu există."));
        if (!file.getOwnerId().equals(userId)) {
            throw ApiException.forbidden("Doar proprietarul poate restaura fișierul.");
        }
        if (file.getDeletedAt() == null) {
            throw ApiException.badRequest("Fișierul nu este în coș.");
        }
        if (file.getFolderId() != null) {
            Folder folder = folderRepository.findById(file.getFolderId()).orElse(null);
            if (folder == null || folder.getDeletedAt() != null) {
                file.setFolderId(null);
            }
        }
        file.setDeletedAt(null);
        return FileResponse.from(fileRepository.save(file));
    }

    @Transactional
    public void purge(UUID userId, UUID fileId) {
        FileEntry file = fileRepository.findById(fileId)
                .orElseThrow(() -> ApiException.notFound("Fișierul nu există."));
        if (!file.getOwnerId().equals(userId)) {
            throw ApiException.forbidden("Doar proprietarul poate șterge definitiv fișierul.");
        }
        if (file.getDeletedAt() == null) {
            throw ApiException.badRequest("Mută fișierul în coș înainte de ștergerea definitivă.");
        }
        Set<UUID> contentIds = cleanupService.collect(List.of(file));
        fileRepository.delete(file);
        cleanupService.delete(contentIds);
    }

    @Transactional(readOnly = true)
    public DownloadResult download(UUID userId, UUID fileId, Integer versionNumber, String shareToken) {
        FileEntry file = accessService.readableFile(fileId, userId, shareToken);
        UUID contentId = file.getContentId();
        if (versionNumber != null) {
            FileVersion version = versionRepository.findByFileIdAndVersionNumber(fileId, versionNumber)
                    .orElseThrow(() -> ApiException.notFound("Versiunea nu există."));
            contentId = version.getContentId();
        }
        ContentStream stream = contentClient.download(contentId);
        return new DownloadResult(
                stream.input(),
                file.getName(),
                normalizeContentType(stream.contentType()),
                stream.size() >= 0 ? stream.size() : file.getSize(),
                stream.checksum() != null ? stream.checksum() : file.getChecksum()
        );
    }

    @Transactional(readOnly = true)
    public List<VersionResponse> versions(UUID userId, UUID fileId, String shareToken) {
        FileEntry file = accessService.readableFile(fileId, userId, shareToken);
        return versionRepository.findByFileIdOrderByVersionNumberDesc(fileId).stream()
                .map(version -> VersionResponse.from(version,
                        version.getVersionNumber() == file.getCurrentVersion()))
                .toList();
    }

    @Transactional
    public FileResponse newVersion(UUID userId, UUID fileId, MultipartFile file, String shareToken) {
        FileEntry entry = accessService.writableFile(fileId, userId, shareToken);
        ContentInfo content = contentClient.upload(file, userId);
        try {
            int nextVersion = nextVersion(entry.getId());
            versionRepository.save(newVersion(entry, nextVersion, content, userId));
            applyContent(entry, content, nextVersion);
            return FileResponse.from(fileRepository.save(entry));
        } catch (RuntimeException e) {
            contentClient.delete(content.id());
            throw e;
        }
    }

    @Transactional
    public FileResponse restoreVersion(UUID userId, UUID fileId, int versionNumber, String shareToken) {
        FileEntry entry = accessService.writableFile(fileId, userId, shareToken);
        FileVersion source = versionRepository.findByFileIdAndVersionNumber(fileId, versionNumber)
                .orElseThrow(() -> ApiException.notFound("Versiunea nu există."));

        int nextVersion = nextVersion(entry.getId());
        FileVersion copy = new FileVersion();
        copy.setFileId(entry.getId());
        copy.setVersionNumber(nextVersion);
        copy.setContentId(source.getContentId());
        copy.setContentType(source.getContentType());
        copy.setSize(source.getSize());
        copy.setChecksum(source.getChecksum());
        copy.setCreatedBy(userId);
        copy.setCreatedAt(Instant.now());
        versionRepository.save(copy);

        entry.setContentId(source.getContentId());
        entry.setContentType(source.getContentType());
        entry.setSize(source.getSize());
        entry.setChecksum(source.getChecksum());
        entry.setCurrentVersion(nextVersion);
        return FileResponse.from(fileRepository.save(entry));
    }

    private FileVersion newVersion(FileEntry entry, int number, ContentInfo content, UUID userId) {
        FileVersion version = new FileVersion();
        version.setFileId(entry.getId());
        version.setVersionNumber(number);
        version.setContentId(content.id());
        version.setContentType(normalizeContentType(content.contentType()));
        version.setSize(content.size());
        version.setChecksum(content.checksum());
        version.setCreatedBy(userId);
        version.setCreatedAt(Instant.now());
        return version;
    }

    private void applyContent(FileEntry entry, ContentInfo content, int version) {
        entry.setContentId(content.id());
        entry.setContentType(normalizeContentType(content.contentType()));
        entry.setSize(content.size());
        entry.setChecksum(content.checksum());
        entry.setCurrentVersion(version);
    }

    private int nextVersion(UUID fileId) {
        return versionRepository.findTopByFileIdOrderByVersionNumberDesc(fileId)
                .map(version -> version.getVersionNumber() + 1)
                .orElse(2);
    }

    private String normalizeContentType(String contentType) {
        return contentType == null || contentType.isBlank()
                ? "application/octet-stream" : contentType;
    }

    private void requireOwnerContext(String shareToken) {
        if (shareToken != null && !shareToken.isBlank()) {
            throw ApiException.forbidden("Operațiunea nu este permisă prin link de partajare.");
        }
    }
}
