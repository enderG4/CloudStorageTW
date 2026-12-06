package com.laborator.metadataservice.repository;

import com.laborator.metadataservice.model.Folder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface FolderRepository extends JpaRepository<Folder, UUID> {

    List<Folder> findByOwnerIdAndParentIdIsNullAndDeletedAtIsNullOrderByNameAsc(UUID ownerId);

    List<Folder> findByOwnerIdAndParentIdAndDeletedAtIsNullOrderByNameAsc(UUID ownerId, UUID parentId);

    List<Folder> findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(UUID ownerId);

    List<Folder> findByParentId(UUID parentId);
}
