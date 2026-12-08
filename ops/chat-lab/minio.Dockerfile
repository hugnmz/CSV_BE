# Official upstream Linux/amd64 release, checksum pinned. No third-party MinIO mirror.
FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl \
    && rm -rf /var/lib/apt/lists/* \
    && curl --fail --location --retry 3 --output /usr/local/bin/minio \
       https://github.com/minio/minio/releases/download/RELEASE.2025-09-07T16-13-09Z/minio.linux-amd64.RELEASE.2025-09-07T16-13-09Z \
    && echo '7c5bd8512c6e966455b1d198209358b2d191c77a83ab377c4073281065fb855f  /usr/local/bin/minio' | sha256sum --check \
    && chmod 755 /usr/local/bin/minio \
    && groupadd --gid 10002 minio && useradd --uid 10002 --gid minio --no-create-home minio \
    && mkdir /data && chown minio:minio /data
USER minio
EXPOSE 9000 9001
ENTRYPOINT ["minio"]
