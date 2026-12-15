---
phase: 6
title: "Phase 6: Verification, Security Tests, Performance & E2E Gates"
status: todo
priority: P1
effort: 4h
dependencies: [1, 2, 3, 4, 5]
---

# Phase 6: Verification, Security Tests, Performance & E2E Gates

## Overview

Validate security defenses for Images and Files (without ClamAV), verify Smart Faststart Remux + WebP thumbnails for Video, confirm N+1 DB query elimination and S3 Lifecycle / `status=temp` Tagging behavior, and pass all backend/frontend CI and E2E gates.

## Files to Create / Modify

- Create: `backend/src/test/java/com/chosinhvien/backend/media/service/impl/ImageMagicByteDetectorTest.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/media/service/impl/FileHeaderSecurityValidatorTest.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/media/service/impl/LibvipsImageProcessorTest.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/media/service/impl/VideoSmartRemuxTest.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/media/service/impl/MediaSyncFastPathAndBindingTest.java`

## Requirements

- [x] **Image Security Tests:**
  - Spoofed `.jpg`/`.png`/`.webp` containing HTML, `<svg>`, PHP, PDF, ZIP, or truncated bytes → rejected immediately by `ImageMagicByteDetector` before writing full file or invoking `libvips`.
  - Pixel bomb (> 40 MP or > 16,384px edge) → rejected by `LibvipsImageProcessor` (`IMAGE_PIXELS_EXCEEDED`).
  - JPEG with EXIF GPS/orientation + trailing payload → clean `display.webp` (≤ 1920px) + `thumbnail.webp` (≤ 400px), EXIF stripped, orientation normalized, `workDir` deleted.
- [x] **File Security & Copy Tests:**
  - Disguised `.pdf`/`.txt`/`.zip` starting with `MZ` (EXE), `\x7fELF`, `#!`, `<svg`, `<html`, `<?php`, `<script` → rejected by `FileHeaderSecurityValidator` (8 KB Range read).
  - Valid PDF/DOCX/ZIP/TXT confirms synchronously via S3 `copyObjectWithTags(..., status=temp)` with 0 full-file download and 0 RabbitMQ messages.
- [x] **Video Smart Remux & STOMP Tests:**
  - H.264/AAC ≤ 1080p MP4 triggers `-c copy -movflags +faststart` remux path + `thumbnail.webp` + `source` deleted from `tmpfs` before thumbnail extraction.
  - Non-H.264 (WebM/HEVC) or > 1080p triggers `libx264` transcode fallback with `+faststart`.
  - `commitReady()` pushes `MediaStatusEvent` to `/user/queue/media-status`.
- [x] **N+1 Query & S3 Tagging Tests:**
  - `MediaListingBindingServiceImpl.replace()` with 15 media invokes batch repository methods (`findByMediaAssetIdIn`, `lockAllByIdInOrderById`), not per-item `findByMediaAssetId`/`lock` loops.
  - Bind clears `status=temp` tags on `afterCommit`; delete/replace restores `status=temp`.
- [x] **CI & E2E Gates:**
  - `cd backend && ./mvnw test -B` passes 100%.
  - `cd frontend && npm run lint && npm run build` passes 100%.
  - Flyway Expand-and-Contract check passes (`V22` has no `DROP`/`RENAME`/`ALTER TYPE`).

## Implementation Steps

1. Write unit tests: `ImageMagicByteDetectorTest`, `FileHeaderSecurityValidatorTest`, `LibvipsImageProcessorTest`, `VideoSmartRemuxTest`, and `MediaSyncFastPathAndBindingTest`.
2. Run backend test suite: `cd backend && ./mvnw test -B`.
3. Run frontend lint & build: `cd frontend && npm run lint && npm run build`.
4. Run full manual E2E verification on dev stack (`docker compose -f docker-compose.dev.yml up -d` + `libvips-tools` + `ffmpeg` installed):
   - **Listing:** Upload 15 mixed items (13 images + 1 H.264 MP4 + 1 PDF) → verify batch init, instant image/PDF `READY`, < 1s video remux + STOMP push, `status=temp` tags cleared after submit (and preserved if modal cancelled), PDF downloads via Presigned GET URL.
   - **Avatar:** Upload new avatar → WebP saved, old avatar tagged `status=temp`.
   - **Chat (2 accounts):** Send multiple images + `Ctrl+V` screenshot + MP4 video + PDF → verify optimistic inline bubbles + circular progress rings, zero `"Đã gửi file"` for images/videos, inline Lightbox, inline `<video>` progressive Range streaming (`moov` → `mdat`), and reload persistence.

## Todo

- [x] Add `ImageMagicByteDetectorTest.java` and `FileHeaderSecurityValidatorTest.java`
- [x] Add `LibvipsImageProcessorTest.java` and `VideoSmartRemuxTest.java`
- [x] Add `MediaSyncFastPathAndBindingTest.java` (batch binding N+1 check + S3 tag toggle + Semaphore 503)
- [x] Run `cd backend && ./mvnw test -B`
- [x] Run `cd frontend && npm run lint && npm run build`
- [x] Execute manual E2E matrix across Listing, Avatar, and 2-account Chat

## Verification

- `cd backend && ./mvnw test -B`
- `cd frontend && npm run lint && npm run build`

## Success Criteria

- All automated security, unit, and regression tests pass; frontend lint & production build pass; manual E2E confirms fast Direct-to-S3 uploads, zero N+1 binding queries, S3 Lifecycle/Tagging cleanup, and smooth inline Image/Video/File UX across Listing, Avatar, and Chat.
