package com.laborator.fileservice.service;

import com.laborator.fileservice.dto.ContentResponse;
import com.laborator.fileservice.exception.ApiException;
import com.laborator.fileservice.model.StoredObject;
import com.laborator.fileservice.repository.StoredObjectRepository;
import com.laborator.fileservice.storage.ObjectStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    private final StoredObjectRepository repository;
    private final ObjectStorage storage;

    public FileStorageService(StoredObjectRepository repository, ObjectStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    @Transactional
    public ContentResponse store(MultipartFile file, UUID ownerId) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Fișierul este gol.");
        }

        UUID contentId = UUID.randomUUID();
        String objectKey = "contents/" + contentId;
        String contentType = file.getContentType() == null
                ? "application/octet-stream" : file.getContentType();
        String filename = file.getOriginalFilename() == null
                ? "file-" + contentId : file.getOriginalFilename();

        MessageDigest digest = sha256();
        try (InputStream raw = file.getInputStream();
             DigestInputStream input = new DigestInputStream(raw, digest)) {
            storage.put(objectKey, input, file.getSize(), contentType);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Fișierul nu poate fi citit.");
        } catch (RuntimeException e) {
            safeDelete(objectKey);
            throw e;
        }

        StoredObject object = new StoredObject();
        object.setId(contentId);
        object.setObjectKey(objectKey);
        object.setOriginalFilename(filename);
        object.setContentType(contentType);
        object.setSize(file.getSize());
        object.setChecksum(HexFormat.of().formatHex(digest.digest()));
        object.setOwnerId(ownerId);
        object.setCreatedAt(Instant.now());

        try {
            return ContentResponse.from(repository.save(object));
        } catch (RuntimeException e) {
            safeDelete(objectKey);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public StoredObject require(UUID contentId) {
        return repository.findById(contentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Conținutul nu există."));
    }

    @Transactional(readOnly = true)
    public InputStream open(UUID contentId) {
        return storage.get(require(contentId).getObjectKey());
    }

    @Transactional
    public void delete(UUID contentId) {
        StoredObject object = require(contentId);
        try {
            storage.delete(object.getObjectKey());
        } catch (RuntimeException e) {
            log.warn("Could not remove object {} from storage: {}", object.getObjectKey(), e.getMessage());
        }
        repository.delete(object);
    }

    private void safeDelete(String objectKey) {
        try {
            storage.delete(objectKey);
        } catch (RuntimeException e) {
            log.warn("Could not roll back object {}: {}", objectKey, e.getMessage());
        }
    }

    private MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
