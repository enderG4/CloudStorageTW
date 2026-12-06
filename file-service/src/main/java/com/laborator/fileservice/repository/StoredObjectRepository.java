package com.laborator.fileservice.repository;

import com.laborator.fileservice.model.StoredObject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface StoredObjectRepository extends JpaRepository<StoredObject, UUID> {
}
