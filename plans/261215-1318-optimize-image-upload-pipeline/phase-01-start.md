---
phase: 1
title: "Phase 1: Infra, Flyway Schema, S3 Lifecycle, Keep-Alive & Retire Legacy Workers"
status: todo
priority: P1
effort: 5h
dependencies: []
---

# Phase 1: Infra, Flyway Schema, S3 Lifecycle, Keep-Alive & Retire Legacy Workers

## Overview

Establish the shared runtime, database schema, and S3/MinIO storage foundation for all 3 media types (`IMAGE`, `VIDEO`, `FILE`): install `libvips` (`vips-tools`), relax `sha256` constraints & add `thumbnail_object_key` on `chat_attachments`, enable OkHttp Keep-Alive pooling, add S3 tagging / `Range` read / server-side `copyObject` / Presigned GET URLs / 1-day Lifecycle rules, and retire ClamAV, `media.light` queue, and `MediaObjectCleanupWorker`.

## Files to Create / Modify / Delete

- Modify: `backend/Dockerfile`
- Modify: `deploy/docker-compose.aws.yml` (optional/clean removal of `clamav` dependency from `backend` service)
- Create: `backend/src/main/resources/db/migration/V22__relax_media_sha256_and_chat_thumbnail.sql`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/entity/ChatAttachment.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/config/MediaUploadProperties.java`
- Modify: `backend/src/main/resources/application.yaml`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/storage/UploadObjectStorage.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/storage/impl/UploadObjectStorageImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/worker/MediaBucketStartupVerifier.java`
- Delete / Retire: `backend/src/main/java/com/chosinhvien/backend/media/worker/MediaObjectCleanupWorker.java`
- Delete / Retire: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/ClamAvMediaVirusScanner.java` & `MediaVirusScanner.java`
- Delete / Retire: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/TikaMediaMimeDetector.java` & `MediaMimeDetector.java`
- Delete / Retire: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/ImageRenditionProcessorImpl.java`

## Requirements

- [x] `backend/Dockerfile` installs `vips-tools` alongside `ffmpeg` (`apk add --no-cache wget curl ffmpeg vips-tools`); dev host installs `libvips-tools` (no Java2D fallback).
- [x] Flyway `V22__relax_media_sha256_and_chat_thumbnail.sql` complies with Expand-and-Contract (no `DROP`/`RENAME`/`ALTER TYPE`):
  - `ALTER TABLE media_uploads ALTER COLUMN source_sha256 DROP NOT NULL;`
  - `ALTER TABLE chat_attachments ALTER COLUMN sha256 DROP NOT NULL;`
  - `ALTER TABLE chat_attachments ADD COLUMN IF NOT EXISTS thumbnail_object_key VARCHAR(500);`
- [x] `UploadObjectStorageImpl` re-enables OkHttp HTTP Keep-Alive (`ConnectionPool(10, 30, TimeUnit.SECONDS)`) and removes forced `Connection: close`.
- [x] `UploadObjectStorage` exposes:
  - `writeWithTags(String bucket, String key, Path file, String contentType, boolean publicCache, Map<String, String> tags)`
  - `clearTags(String bucket, String key)` (`deleteObjectTags`)
  - `setTags(String bucket, String key, Map<String, String> tags)` (`setObjectTags`)
  - `readRange(String bucket, String key, String version, long offset, long length)` (`GetObjectArgs.offset().length()` for 8 KB RAM inspection)
  - `copyObjectWithTags(String srcBucket, String srcKey, String srcVersion, String dstBucket, String dstKey, String contentType, Map<String, String> tags)` (S3 Server-Side Copy with `REPLACE` metadata/tagging)
  - `presignGetUrl(String bucket, String key, Duration ttl, String downloadFilename, String overrideContentType)` using `signerClient`
  - `ensureLifecycleRules()` configuring 1-day expiration + 1-day `AbortIncompleteMultipartUpload` on `media-quarantine`, and 1-day expiration for tag `status=temp` on `listing-images` and `chat-private`.
- [x] `MediaObjectCleanupWorker`, `ClamAvMediaVirusScanner`, `TikaMediaMimeDetector`, and `ImageRenditionProcessorImpl` are cleanly removed (and `clamav` dependency detached from `backend` in `deploy/docker-compose.aws.yml`).

## Implementation Steps

1. **Docker & Compose (`backend/Dockerfile`, `deploy/docker-compose.aws.yml`):**
   - Add `vips-tools` to `apk add` in `backend/Dockerfile`.
   - Remove `clamav` from `backend.depends_on` (and remove/comment unused `clamav` service in `deploy/docker-compose.aws.yml` to reclaim ~1 GB RAM on EC2).
2. **Flyway Migration & Entity (`V22__relax_media_sha256_and_chat_thumbnail.sql`, `ChatAttachment.java`):**
   - Create `V22__relax_media_sha256_and_chat_thumbnail.sql` relaxing `NOT NULL` on `media_uploads.source_sha256` and `chat_attachments.sha256`, and adding `chat_attachments.thumbnail_object_key VARCHAR(500)`.
   - Add `@Column(name = "thumbnail_object_key", length = 500) private String thumbnailObjectKey;` to `ChatAttachment.java`.
3. **Config Properties (`MediaUploadProperties.java`, `application.yaml`):**
   - Add `vipsThumbnailBin = "vipsthumbnail"`, `vipsHeaderBin = "vipsheader"`, `imageMaxConcurrency = 4`, `imageAcquireTimeout = Duration.ofSeconds(5)`, `imageProcessTimeout = Duration.ofSeconds(10)`, `imageDisplayQuality = 82`, `imageThumbnailQuality = 78`, `imageMaxEdgePx = 16384`, `presignedGetTtl = Duration.ofMinutes(10)`, `lifecycleAutoConfigure = true`.
4. **S3/MinIO Storage Client Upgrade (`UploadObjectStorage.java`, `UploadObjectStorageImpl.java`):**
   - Replace `ConnectionPool(0, 1, MILLISECONDS)` + `Connection: close` with `ConnectionPool(10, 30, TimeUnit.SECONDS)` + `retryOnConnectionFailure(true)`.
   - Use `UploadObjectArgs` (file-backed, repeatable on retry) for `writeWithTags`, attaching `Cache-Control` and `tags` (`Map.of("status", "temp")`).
   - Implement `clearTags`, `setTags`, `readRange`, `copyObjectWithTags` (via `CopyObjectArgs` with `CopySource` + `TaggingDirective.REPLACE` + `tags`), and `presignGetUrl` (supporting optional `response-content-disposition=attachment; filename="..."` & `response-content-type=application/octet-stream` query params).
   - Implement `ensureLifecycleRules()` idempotently (log warning and continue if IAM denies `PutBucketLifecycleConfiguration` on managed AWS S3).
   - Wire `storage.ensureLifecycleRules()` into `MediaBucketStartupVerifier`.
5. **Retire Obsolete Workers & Scanners:**
   - Remove `MediaObjectCleanupWorker`, `ClamAvMediaVirusScanner`, `MediaVirusScanner`, `TikaMediaMimeDetector`, `MediaMimeDetector`, and `ImageRenditionProcessorImpl` (clean up unused beans/references in Phase 2 & 3).

## Todo

- [x] Add `vips-tools` to `backend/Dockerfile` and detach `clamav` in `deploy/docker-compose.aws.yml`
- [x] Create `V22__relax_media_sha256_and_chat_thumbnail.sql` and update `ChatAttachment.java`
- [x] Add `libvips`, `Semaphore`, and presigned URL properties to `MediaUploadProperties.java` and `application.yaml`
- [x] Upgrade `UploadObjectStorageImpl.java` with Keep-Alive, tagging, `readRange`, `copyObjectWithTags`, `presignGetUrl`, and `ensureLifecycleRules`
- [x] Wire `ensureLifecycleRules()` into `MediaBucketStartupVerifier.java`
- [x] Remove `MediaObjectCleanupWorker`, ClamAV scanner, Tika detector, and `ImageRenditionProcessorImpl`

## Verification

- `cd backend && ./mvnw compile -B` (after Phase 2 & 3 remove references to retired classes, or compile-check storage module).
- Verify `V22` has zero breaking DDL (`DROP`/`RENAME`/`ALTER TYPE` absent).
- Verify MinIO dev buckets receive 1-day lifecycle rules on startup.

## Success Criteria

- Storage layer supports HTTP Keep-Alive, `status=temp` tagging, 8 KB Range reads, S3 Server-Side `copyObject`, Presigned GET URLs, and 1-day Lifecycle rules; `vips-tools` configured in Docker; Flyway `V22` ready.
