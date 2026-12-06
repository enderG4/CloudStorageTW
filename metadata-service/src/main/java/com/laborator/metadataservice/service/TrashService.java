package com.laborator.metadataservice.service;

import com.laborator.metadataservice.dto.TrashResponse;
import com.laborator.metadataservice.repository.FileEntryRepository;
import com.laborator.metadataservice.repository.FolderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class TrashService {

    private final FolderRepository folderRepository;
    private final FileEntryRepository fileRepository;

    public TrashService(FolderRepository folderRepository, FileEntryRepository fileRepository) {
        this.folderRepository = folderRepository;
        this.fileRepository = fileRepository;
    }

    @Transactional(readOnly = true)
    public TrashResponse list(UUID userId) {
        var folders = folderRepository.findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(userId)
                .stream()
                .map(folder -> new TrashResponse.TrashFolder(folder.getId(), folder.getName(),
                        folder.getParentId(), folder.getDeletedAt()))
                .toList();
        var files = fileRepository.findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(userId)
                .stream()
                .map(file -> new TrashResponse.TrashFile(file.getId(), file.getName(),
                        file.getFolderId(), file.getSize(), file.getDeletedAt()))
                .toList();
        return new TrashResponse(folders, files);
    }
}
