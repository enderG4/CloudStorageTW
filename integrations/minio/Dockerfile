# MinIO stopped publishing community Docker images, but the official release
# binaries are still available on GitHub. Build a small image from the last
# community binary release instead of relying on a registry image.
FROM alpine:3.20 AS download

ARG MINIO_RELEASE=RELEASE.2025-09-07T16-13-09Z
ARG TARGETARCH=amd64

RUN apk add --no-cache ca-certificates curl \
    && case "$TARGETARCH" in \
         amd64) ARCH=amd64 ;; \
         arm64) ARCH=arm64 ;; \
         *) echo "Unsupported architecture: $TARGETARCH" >&2; exit 1 ;; \
       esac \
    && curl -fsSL -o /minio \
       "https://github.com/minio/minio/releases/download/${MINIO_RELEASE}/minio.linux-${ARCH}.${MINIO_RELEASE}" \
    && chmod +x /minio

FROM alpine:3.20

RUN apk add --no-cache ca-certificates \
    && addgroup -S minio \
    && adduser -S -G minio minio \
    && mkdir -p /data /home/minio \
    && chown -R minio:minio /data /home/minio

COPY --from=download /minio /usr/local/bin/minio

ENV HOME=/home/minio
USER minio
EXPOSE 9000 9001

HEALTHCHECK --interval=10s --timeout=5s --retries=12 \
    CMD wget -qO- http://127.0.0.1:9000/minio/health/ready >/dev/null || exit 1

ENTRYPOINT ["minio"]
CMD ["server", "/data", "--console-address", ":9001"]
