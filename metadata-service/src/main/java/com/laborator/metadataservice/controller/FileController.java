package com.laborator.metadataservice.controller;

import com.laborator.metadataservice.dto.DownloadResult;
import com.laborator.metadataservice.dto.FileResponse;
import com.laborator.metadataservice.dto.MoveRequest;
import com.laborator.metadataservice.dto.RenameRequest;
import com.laborator.metadataservice.dto.VersionResponse;
import com.laborator.metadataservice.service.FileService;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/files")
public class FileController {

    private final FileService fileService;

    public FileController(FileService fileService) {
        this.fileService = fileService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public FileResponse upload(@RequestHeader("X-User-Id") UUID userId,
                               @RequestHeader(value = "X-Share-Token", required = false) String shareToken,
                               @RequestParam("file") MultipartFile file,
                               @RequestParam(required = false) UUID folderId,
                               @RequestParam(required = false) String name) {
        return fileService.upload(userId, file, folderId, name, shareToken);
    }

    @GetMapping("/{id}")
    public FileResponse get(@RequestHeader("X-User-Id") UUID userId,
                            @PathVariable UUID id,
                            @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return fileService.get(userId, id, shareToken);
    }

    @PatchMapping("/{id}")
    public FileResponse rename(@RequestHeader("X-User-Id") UUID userId,
                               @PathVariable UUID id,
                               @Valid @RequestBody RenameRequest request,
                               @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return fileService.rename(userId, id, request, shareToken);
    }

    @PatchMapping("/{id}/move")
    public FileResponse move(@RequestHeader("X-User-Id") UUID userId,
                             @PathVariable UUID id,
                             @RequestBody MoveRequest request,
                             @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return fileService.move(userId, id, request, shareToken);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestHeader("X-User-Id") UUID userId,
                       @PathVariable UUID id,
                       @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        fileService.delete(userId, id, shareToken);
    }

    @PostMapping("/{id}/restore")
    public FileResponse restore(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) {
        return fileService.restore(userId, id);
    }

    @DeleteMapping("/{id}/purge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void purge(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) {
        fileService.purge(userId, id);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<StreamingResponseBody> download(@RequestHeader("X-User-Id") UUID userId,
                                                          @PathVariable UUID id,
                                                          @RequestParam(required = false) Integer version,
                                                          @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        DownloadResult result = fileService.download(userId, id, version, shareToken);
        StreamingResponseBody body = output -> {
            try (InputStream input = result.input()) {
                input.transferTo(output);
            }
        };

        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(parseContentType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(result.filename(), StandardCharsets.UTF_8)
                        .build().toString());
        if (result.size() >= 0) {
            response.contentLength(result.size());
        }
        if (result.checksum() != null) {
            response.header("X-Content-Checksum", result.checksum());
        }
        return response.body(body);
    }

    @GetMapping("/{id}/versions")
    public List<VersionResponse> versions(@RequestHeader("X-User-Id") UUID userId,
                                          @PathVariable UUID id,
                                          @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return fileService.versions(userId, id, shareToken);
    }

    @PostMapping(value = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public FileResponse newVersion(@RequestHeader("X-User-Id") UUID userId,
                                   @PathVariable UUID id,
                                   @RequestHeader(value = "X-Share-Token", required = false) String shareToken,
                                   @RequestParam("file") MultipartFile file) {
        return fileService.newVersion(userId, id, file, shareToken);
    }

    @PostMapping("/{id}/versions/{versionNumber}/restore")
    public FileResponse restoreVersion(@RequestHeader("X-User-Id") UUID userId,
                                       @PathVariable UUID id,
                                       @PathVariable int versionNumber,
                                       @RequestHeader(value = "X-Share-Token", required = false) String shareToken) {
        return fileService.restoreVersion(userId, id, versionNumber, shareToken);
    }

    private MediaType parseContentType(String contentType) {
        try {
            return contentType == null || contentType.isBlank()
                    ? MediaType.APPLICATION_OCTET_STREAM
                    : MediaType.parseMediaType(contentType);
        } catch (IllegalArgumentException e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
