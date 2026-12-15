---
title: "Optimize Media Upload Pipeline (Image, Video & File — Listing, Avatar & Chat)"
description: "Unified Direct-to-S3 media optimization: sync Image (libvips WebP) & File (8KB header + S3 copyObject) Fast-Paths, video-only RabbitMQ + Smart Faststart Remux + STOMP push, S3 Lifecycle/Tagging cleanup, N+1 DB fix, and inline Chat/Listing UX."
status: pending
priority: P1
effort: 4d
tags: [backend, frontend, media, performance, security, ux, database]
blockedBy: []
blocks: []
created: 2026-12-15
---

# Optimize Media Upload Pipeline (Image, Video & File — Listing, Avatar & Chat)

## Overview

End-to-end optimization of **Image**, **Video**, and **File** upload, processing, storage lifecycle, and UX across **Listing**, **Avatar**, and **Chat** while keeping **Direct Upload to S3/MinIO (`media-quarantine`)** for all 3 types:

- **Shared Foundation:** Drop client-side SHA-256 across all types, batch `init+credentials` without user row locks (Redis rate-limit), enable OkHttp Keep-Alive for MinIO/S3, eliminate N+1 DB queries in binding/reaper services (~60–90 queries → ~4), retire ClamAV, retire `media.light` queue, and replace `MediaObjectCleanupWorker` with **1-day S3 Lifecycle + `status=temp` Object Tagging**.
- **Image (`IMAGE`):** Sync `/confirm` Fast-Path (`Semaphore(4)` on Virtual Threads) with **12-byte RAM magic-byte check** + **`libvips` WebP CDR** (`VIPS_BLOCK_UNTRUSTED=1`, ≤ 40 MP, EXIF autorot & strip) — 0 RabbitMQ, 0 `MediaJob`, 0 Tika/ClamAV, 0 polling.
- **File (`FILE`):** Sync `/confirm` Fast-Path with **8 KB `Range` GET header check on RAM** + **S3 Server-Side `copyObject`** (`media-quarantine` → `chat-private` with `status=temp`) — 0 full-file download/re-upload through Backend, 0 RabbitMQ; downloads via Presigned GET URL (`Content-Disposition: attachment`).
- **Video (`VIDEO`):** Dedicated single RabbitMQ queue (`media.video`) with immediate `afterCommit` dispatch, **Smart Faststart Remux (`-c copy -movflags +faststart` < 0.5s for H.264/AAC ≤ 1080p; transcode fallback otherwise)** + `thumbnail.webp`, **STOMP `/user/queue/media-status`** push, and inline progressive streaming (`moov` → `mdat` via HTTP `Range` on Presigned GET URL).
- **UX:** Immediate optimistic image/video previews with circular SVG progress rings across Listing, Avatar, and Chat; inline Chat image (with Lightbox) & inline Chat `<video>` player (removing `"Đã gửi file"` for images/videos); multi-select & `Ctrl+V` paste in Chat.

## Phases

| # | Phase | Status |
|---|-------|--------|
| 1 | [Phase 1: Infra, Flyway Schema, S3 Lifecycle, Keep-Alive & Retire Legacy Workers](./phase-01-start.md) | Pending |
| 2 | [Phase 2: Backend Sync Fast-Path (Image & File), Batch Init, Presigned Delivery & N+1 Fix](./phase-02-backend-image-fast-path-and-libvips.md) | Pending |
| 3 | [Phase 3: Backend Video Pipeline (media.video Only, Smart Faststart Remux & STOMP Push)](./phase-03-frontend-listing-avatar-upload-ux.md) | Pending |
| 4 | [Phase 4: Frontend Listing & Avatar UX (Image, Video & File)](./phase-04-frontend-chat-inline-image-ux.md) | Pending |
| 5 | [Phase 5: Frontend Chat Inline Image & Video UX + Presigned File Download](./phase-05-verification-security-and-regression.md) | Pending |
| 6 | [Phase 6: Verification, Security Tests, Performance & E2E Gates](./phase-06-verification-security-and-e2e.md) | Pending |

## Success Criteria

- [ ] Direct Upload to S3/MinIO (`media-quarantine`) preserved for all 3 types; 0 client-side SHA-256; 0 user row locks; batch `init-uploads` returns embedded POST credentials.
- [ ] `IMAGE` & `FILE` confirm synchronously (`200 OK`, `READY`/`AVAILABLE`) with 0 RabbitMQ messages, 0 `MediaJob`/`MediaOutbox`, 0 ClamAV/Tika; `FILE` uses 8 KB RAM check + S3 `copyObject` (0 bytes re-uploaded).
- [ ] `VIDEO` runs on sole RabbitMQ queue `media.video` with `afterCommit` dispatch, Smart Faststart Remux (`-c copy -movflags +faststart` < 0.5s when H.264/AAC ≤ 1080p), `thumbnail.webp`, and STOMP `/user/queue/media-status` push.
- [ ] `MediaObjectCleanupWorker` and `media.light` retired; 1-day S3 Lifecycle cleans `media-quarantine` and `status=temp` tagged objects on `listing-images`/`chat-private`; N+1 queries eliminated in binding & reaper.
- [ ] Chat renders optimistic image/video bubbles + circular progress rings immediately, displays images inline (+ Lightbox) and videos inline (`<video>` streaming `moov` → `mdat` via Presigned GET URL), and never shows `"Đã gửi file"` for images/videos.
- [ ] `./mvnw test -B` and `npm run lint && npm run build` pass cleanly.

<!-- slug: optimize-image-upload-pipeline -->
