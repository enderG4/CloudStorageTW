package com.laborator.metadataservice.client;

import com.laborator.metadataservice.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

@Component
public class HttpContentClient implements ContentClient {

    private static final Logger log = LoggerFactory.getLogger(HttpContentClient.class);

    private final RestClient restClient;
    private final HttpClient httpClient;
    private final String baseUrl;
    private final String internalToken;

    public HttpContentClient(@Value("${clients.file-service.url}") String baseUrl,
                             @Value("${app.internal-token}") String internalToken) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.internalToken = internalToken;
        this.restClient = RestClient.builder().baseUrl(this.baseUrl).build();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    @Override
    public ContentInfo upload(MultipartFile file, UUID ownerId) {
        try {
            String contentType = file.getContentType() == null
                    ? "application/octet-stream" : file.getContentType();
            MultipartBodyBuilder body = new MultipartBodyBuilder();
            body.part("file", new InputStreamResource(file.getInputStream()) {
                        @Override
                        public String getFilename() {
                            return file.getOriginalFilename();
                        }

                        @Override
                        public long contentLength() {
                            return file.getSize();
                        }
                    })
                    .contentType(MediaType.parseMediaType(contentType));

            ContentInfo info = restClient.post()
                    .uri("/internal/contents")
                    .header("X-Internal-Token", internalToken)
                    .header("X-User-Id", ownerId.toString())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body.build())
                    .retrieve()
                    .body(ContentInfo.class);
            if (info == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Serviciul de fișiere a returnat un răspuns gol.");
            }
            return info;
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Fișierul nu poate fi citit.");
        } catch (RestClientResponseException e) {
            throw map(e);
        } catch (ResourceAccessException e) {
            log.error("File service is unreachable: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Serviciul de fișiere nu este disponibil.");
        }
    }

    @Override
    public ContentStream download(UUID contentId) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/internal/contents/" + contentId))
                .timeout(Duration.ofMinutes(5))
                .header("X-Internal-Token", internalToken)
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                try (InputStream ignored = response.body()) {
                    // close the error body
                }
                if (response.statusCode() == 404) {
                    throw ApiException.notFound("Conținutul nu există.");
                }
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Conținutul nu poate fi descărcat.");
            }
            String contentType = response.headers().firstValue("Content-Type")
                    .orElse("application/octet-stream");
            long size = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            String checksum = response.headers().firstValue("X-Content-Checksum").orElse(null);
            return new ContentStream(response.body(), contentType, size, checksum);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Serviciul de fișiere nu este disponibil.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Descărcarea a fost întreruptă.");
        }
    }

    @Override
    public void delete(UUID contentId) {
        try {
            restClient.delete()
                    .uri("/internal/contents/{id}", contentId)
                    .header("X-Internal-Token", internalToken)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != 404) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "Conținutul nu poate fi șters.");
            }
        } catch (ResourceAccessException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Serviciul de fișiere nu este disponibil.");
        }
    }

    private ApiException map(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        if (status == 404) {
            return ApiException.notFound("Conținutul nu există.");
        }
        if (status == 413) {
            return ApiException.badRequest("Fișierul depășește dimensiunea maximă permisă.");
        }
        if (status == 400) {
            return ApiException.badRequest("Fișierul nu a putut fi procesat.");
        }
        return new ApiException(HttpStatus.BAD_GATEWAY, "Serviciul de fișiere nu este disponibil.");
    }
}
