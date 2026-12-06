package com.laborator.metadataservice.repository;

import com.laborator.metadataservice.model.FileEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface FileEntryRepository extends JpaRepository<FileEntry, UUID> {

    List<FileEntry> findByOwnerIdAndFolderIdIsNullAndDeletedAtIsNullOrderByNameAsc(UUID ownerId);

    List<FileEntry> findByOwnerIdAndFolderIdAndDeletedAtIsNullOrderByNameAsc(UUID ownerId, UUID folderId);

    List<FileEntry> findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(UUID ownerId);

    List<FileEntry> findByFolderId(UUID folderId);
}
