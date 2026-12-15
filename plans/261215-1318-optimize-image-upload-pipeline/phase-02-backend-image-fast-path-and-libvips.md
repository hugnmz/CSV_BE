---
phase: 2
title: "Phase 2: Backend Sync Fast-Path (Image & File), Batch Init, Presigned Delivery & N+1 Fix"
status: todo
priority: P1
effort: 10h
dependencies: [1]
---

# Phase 2: Backend Sync Fast-Path (Image & File), Batch Init, Presigned Delivery & N+1 Fix

## Overview

Implement synchronous `/confirm` Fast-Paths for both **`IMAGE`** (12-byte RAM magic check + `libvips` WebP CDR) and **`FILE`** (8 KB RAM magic check + S3 `copyObject`), introduce batch `init-uploads` with embedded POST credentials and Redis rate-limiting (removing `userRepository.lockForChatQuota` and client `sourceSha256`), eliminate N+1 DB queries across binding & reaper services, wire `status=temp` tag toggling on bind/delete, and expose Presigned GET URLs for Chat media and Listing/Chat file downloads.

## Files to Create / Modify

- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/ImageMagicByteDetector.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/FileHeaderSecurityValidator.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/LibvipsImageProcessor.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/RedisUploadRateLimiter.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/dto/request/BatchInitMediaUploadRequest.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/dto/response/PresignedDownloadUrlResponse.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/dto/request/InitMediaUploadRequest.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/dto/response/MediaUploadStatusResponse.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/controller/MediaUploadController.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/controller/ListingFileController.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/MediaUploadService.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaUploadServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/UploadInitStore.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/UploadInitStoreImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/UploadConfirmStore.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/UploadConfirmStoreImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/ChatUploadBridgeImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/ListingFileDeliveryServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/repository/MediaUploadRepository.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/repository/UploadSessionRepository.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/repository/MediaObjectRepository.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaListingBindingServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaAvatarBindingServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaChatBindingServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/worker/UploadSessionReaper.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/response/ChatAttachmentResponse.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ChatAttachmentServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/controller/ChatAttachmentController.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/repository/MessageRepository.java`

## Requirements

- [x] `InitMediaUploadRequest.sourceSha256` is optional (`@Nullable`) for **ALL 3 kinds** (`IMAGE`, `VIDEO`, `FILE`).
- [x] `POST /api/v1/media/init-uploads` (batch up to 15 items) and `POST /api/v1/media/init-upload` run in **1 DB transaction** (no `userRepository.lockForChatQuota` — uses `RedisUploadRateLimiter`), skip writing `MediaObject (SOURCE)`, and return embedded `uploadCredentials` (S3 POST Policy) for `TransferMode.POST` items.
- [x] **`IMAGE` Sync `/confirm` Fast-Path:**
  - Bounded by `Semaphore(imageMaxConcurrency = 4)` with `tryAcquire(5s)` (returns retryable 503 `STORAGE_UNAVAILABLE` on contention).
  - `ImageMagicByteDetector` checks first **12 bytes in RAM** (`JPEG`, `PNG`, `WebP`), aborting stream immediately on mismatch.
  - `LibvipsImageProcessor` runs `vipsheader` (≤ 40 MP, max edge ≤ 16,384px) and `vipsthumbnail` (`VIPS_BLOCK_UNTRUSTED=1`, `VIPS_CONCURRENCY=1`, 10s timeout, `autorot`, `[strip,Q=82]` `display.webp` ≤ 1920px + `[strip,Q=78]` `thumbnail.webp` ≤ 400px for Listing/Avatar; `display.webp` only for Chat) in `tmpfs /tmp/media-work/img-*`, cleaned in `finally`.
  - Parallel PUT via Virtual Threads with tag `status=temp` → 1 DB tx (`commitSyncReady`) → returns `200 OK (READY)` immediately (0 RabbitMQ, 0 `MediaJob`, 0 `MediaOutbox`).
- [x] **`FILE` Sync `/confirm` Fast-Path (Zero-Download Copy):**
  - `FileHeaderSecurityValidator` reads only **first 8 KB (`readRange(0, 8192)`)** on RAM → rejects executable/script signatures (`MZ`, `\x7fELF`, `#!`, `<html`, `<svg`, `<?php`, `<script`, Mach-O) and validates expected family (`%PDF-`, `PK\x03\x04`, `D0 CF 11 E0`, or UTF-8 text).
  - Calls `storage.copyObjectWithTags()` (S3 Server-Side Copy `media-quarantine` → `chat-private` with tag `status=temp`) — **0 full-file download/upload through Backend**.
  - 1 DB tx (`commitSyncReady`) → returns `200 OK (READY)` immediately (0 RabbitMQ, 0 `MediaJob`, 0 `MediaOutbox`).
- [x] **N+1 Query Elimination:**
  - `MediaListingBindingServiceImpl.replace()` uses batch queries: `findByMediaAssetIdIn(allAssetIds)`, `lockAllByIdInOrderById(sessionIds)`, `lockAllByIdInOrderById(uploadIds)`, `findByUploadIdIn(releasedUploadIds)` → **~4 queries total** instead of ~60–90.
  - `UploadSessionReaper.reapSingleSession()` replaces per-item `messageRepository.existsByAttachmentId(...)` loop with a single batch query `messageRepository.findBoundAttachmentIds(attachmentIds)`.
  - Binding services register `TransactionSynchronization.afterCommit()` to call `storage.clearTags()` in parallel (Virtual Threads) for newly bound objects, and `storage.setTags(..., status=temp)` for removed/replaced objects.
- [x] **Presigned GET Delivery (No byte streaming through Backend):**
  - `ChatAttachmentResponse` returns `mediaUrl` (presigned GET URL for Image/Video) and `thumbnailUrl` (presigned GET URL for Video poster).
  - `GET /api/v1/chat/attachments/{id}/url` returns fresh Presigned GET URL (`attachment` disposition for `FILE`, inline for `IMAGE`/`VIDEO`).
  - `GET /api/v1/listings/{postId}/media/{assetId}/url` returns Presigned GET URL with `response-content-disposition=attachment` and `application/octet-stream` for Listing `FILE` downloads.

## Implementation Steps

1. **RAM Validators (`ImageMagicByteDetector.java`, `FileHeaderSecurityValidator.java`):**
   - Implement 12-byte JPEG/PNG/WebP header check with bounded streaming to `tmpfs`.
   - Implement 8 KB `Range` GET header validator blocking active/executable signatures (`MZ`, `\x7fELF`, `CAFEBABE`/`FEEDFACE`, `#!`, `<html`, `<!doctype`, `<svg`, `<?php`, `<script`) and matching allowed document/archive/text families.
2. **`libvips` Processor (`LibvipsImageProcessor.java`):**
   - Use `ProcessBuilder(List<String>)` (no shell), fixed filenames (`source.bin`, `display.webp`, `thumbnail.webp`) inside UUID `workDir` on `/tmp/media-work`.
   - Set env `VIPS_BLOCK_UNTRUSTED=1`, `VIPS_CONCURRENCY=1`; enforce `vipsheader` pixel check (≤ 40 MP, ≤ 16384px) and `vipsthumbnail --size 1920x1920> --rotate -o display.webp[strip,Q=82]` (+ `400x400>` `[strip,Q=78]` for Listing/Avatar), hard 10s timeout, always `destroyForcibly()` & delete `workDir` in `finally`.
3. **Batch Init, Embedded Credentials & Redis Rate Limiter:**
   - Implement `RedisUploadRateLimiter` (`INCR` + `EXPIRE 60s` per `ownerId`).
   - Update `UploadInitStoreImpl` (`initialize` & `initializeBatch`): drop `lockForChatQuota`, drop `MediaObject (SOURCE)` insert, allow `sourceSha256 == null`.
   - Update `MediaUploadServiceImpl`: sign POST policies outside DB tx and embed in `MediaUploadStatusResponse`; add `POST /api/v1/media/init-uploads`.
4. **Sync `/confirm` for `IMAGE` & `FILE`:**
   - Branch in `MediaUploadServiceImpl.confirm()`:
     - `IMAGE`: `Semaphore(4)` → `stat` → `ImageMagicByteDetector` → `LibvipsImageProcessor` → parallel `writeWithTags(..., status=temp)` → `confirmStore.commitSyncReady(...)`.
     - `FILE`: `stat` → `FileHeaderSecurityValidator` (8 KB Range) → `copyObjectWithTags(..., status=temp)` → `confirmStore.commitSyncReady(...)`.
     - `VIDEO`: delegates to Phase 3 async `media.video` path.
   - Update `ChatUploadBridgeImpl` to accept nullable `sha256` on reserve and update final `objectKey`, `thumbnailObjectKey`, `contentType`, `sizeBytes`, `sha256` on ready.
5. **Batch Binding (N+1 Fix) & S3 Tag Toggling:**
   - Add batch `IN` + `ORDER BY id` lock methods to `MediaUploadRepository`, `UploadSessionRepository`, `MediaObjectRepository`, `MessageRepository`.
   - Refactor `MediaListingBindingServiceImpl`, `MediaAvatarBindingServiceImpl`, `MediaChatBindingServiceImpl`, and `UploadSessionReaper` to eliminate every query inside loops.
   - Hook `TransactionSynchronization.afterCommit()` to `clearTags` on bound objects and `setTags(status=temp)` on released objects using Virtual Threads.
6. **Presigned GET Endpoints:**
   - Extend `ChatAttachmentResponse` with `mediaUrl` and `thumbnailUrl`; add `GET /api/v1/chat/attachments/{id}/url` in `ChatAttachmentController`.
   - Add `GET /api/v1/listings/{postId}/media/{assetId}/url` in `ListingFileController` + `ListingFileDeliveryServiceImpl`.

## Todo

- [x] Implement `ImageMagicByteDetector.java` (12-byte RAM check)
- [x] Implement `FileHeaderSecurityValidator.java` (8 KB Range GET check)
- [x] Implement `LibvipsImageProcessor.java` (`vipsheader` + `vipsthumbnail` with `VIPS_BLOCK_UNTRUSTED=1`)
- [x] Implement `RedisUploadRateLimiter.java` and batch `POST /api/v1/media/init-uploads` with embedded POST credentials
- [x] Implement sync `/confirm` Fast-Path for `IMAGE` (`Semaphore(4)`) and `FILE` (S3 `copyObject`)
- [x] Refactor `MediaListingBindingServiceImpl`, `MediaAvatarBindingServiceImpl`, `MediaChatBindingServiceImpl`, and `UploadSessionReaper` to eliminate N+1 queries and toggle `status=temp` tags on `afterCommit`
- [x] Add Presigned GET URLs to `ChatAttachmentResponse`, `ChatAttachmentController`, and `ListingFileController`

## Verification

- `cd backend && ./mvnw compile -B` (after Phase 3 completes worker cleanup)
- Verify Hibernate SQL logs during 15-media listing bind show ≤ 5 queries instead of 60+.

## Success Criteria

- `IMAGE` and `FILE` confirm synchronously in 1 HTTP call (~50–250ms) with zero RabbitMQ/ClamAV/Tika; binding 15 media executes in batch queries with zero N+1; Chat & Listing files serve via Presigned GET URLs.
