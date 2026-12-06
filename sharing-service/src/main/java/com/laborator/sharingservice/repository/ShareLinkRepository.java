package com.laborator.sharingservice.repository;

import com.laborator.sharingservice.model.ShareLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShareLinkRepository extends JpaRepository<ShareLink, UUID> {

    List<ShareLink> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    Optional<ShareLink> findByToken(String token);
}
