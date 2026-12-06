package com.laborator.fileservice.controller;

import com.laborator.fileservice.dto.ContentResponse;
import com.laborator.fileservice.model.StoredObject;
import com.laborator.fileservice.service.FileStorageService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/internal/contents")
public class ContentController {

    private final FileStorageService fileStorageService;

    public ContentController(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContentResponse upload(@RequestParam("file") MultipartFile file,
                                  @RequestHeader("X-User-Id") UUID ownerId) {
        return fileStorageService.store(file, ownerId);
    }

    @GetMapping("/{id}")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable UUID id) {
        StoredObject object = fileStorageService.require(id);
        StreamingResponseBody body = output -> {
            try (InputStream input = fileStorageService.open(id)) {
                input.transferTo(output);
            }
        };
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(object.getContentType()))
                .contentLength(object.getSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(object.getOriginalFilename(), StandardCharsets.UTF_8)
                        .build().toString())
                .header("X-Content-Checksum", object.getChecksum())
                .body(body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        fileStorageService.delete(id);
    }
}
