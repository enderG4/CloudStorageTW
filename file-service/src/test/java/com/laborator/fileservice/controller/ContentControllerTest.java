package com.laborator.fileservice.controller;

import com.laborator.fileservice.dto.ContentResponse;
import com.laborator.fileservice.model.StoredObject;
import com.laborator.fileservice.service.FileStorageService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContentControllerTest {

    private final FileStorageService service = Mockito.mock(FileStorageService.class);
    private final ContentController controller = new ContentController(service);
    private final UUID id = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();

    @Test
    void uploadDelegatesToService() {
        MockMultipartFile file = new MockMultipartFile("file", "a.txt", "text/plain", new byte[]{1});
        ContentResponse expected = new ContentResponse(id, "a.txt", "text/plain", 1, "checksum");
        when(service.store(file, owner)).thenReturn(expected);

        ContentResponse response = controller.upload(file, owner);

        assertThat(response).isEqualTo(expected);
    }

    @Test
    void downloadStreamsContentWithHeaders() throws Exception {
        StoredObject object = new StoredObject();
        object.setId(id);
        object.setObjectKey("contents/" + id);
        object.setOriginalFilename("a.txt");
        object.setContentType("text/plain");
        object.setSize(5);
        object.setChecksum("checksum");
        object.setOwnerId(owner);
        when(service.require(id)).thenReturn(object);
        when(service.open(id)).thenReturn(new ByteArrayInputStream("salut".getBytes()));

        ResponseEntity<StreamingResponseBody> response = controller.download(id);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        response.getBody().writeTo(output);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.TEXT_PLAIN);
        assertThat(response.getHeaders().getContentLength()).isEqualTo(5);
        assertThat(response.getHeaders().getFirst("Content-Disposition")).contains("a.txt");
        assertThat(response.getHeaders().getFirst("X-Content-Checksum")).isEqualTo("checksum");
        assertThat(output.toString()).isEqualTo("salut");
    }

    @Test
    void deleteDelegatesToService() {
        controller.delete(id);

        verify(service).delete(id);
    }
}
