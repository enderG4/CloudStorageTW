package com.laborator.metadataservice.repository;

import com.laborator.metadataservice.model.FileVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FileVersionRepository extends JpaRepository<FileVersion, UUID> {

    List<FileVersion> findByFileIdOrderByVersionNumberDesc(UUID fileId);

    Optional<FileVersion> findByFileIdAndVersionNumber(UUID fileId, int versionNumber);

    Optional<FileVersion> findTopByFileIdOrderByVersionNumberDesc(UUID fileId);
}
