# 2026-12-15 — Implement: Unified Media Upload Pipeline Optimization (Image, Video & File)

## Plan Implemented
- `plans/261215-1318-optimize-image-upload-pipeline/plan.md`

## What Was Delivered
1. **Infra, Schema & Storage Foundation (Phase 1):**
   - Added `vips-tools` to `backend/Dockerfile`; detached `clamav` dependency from `backend` in `deploy/docker-compose.aws.yml`.
   - Added Flyway Expand-and-Contract migration `V22__relax_media_sha256_and_chat_thumbnail.sql` (nullable `source_sha256`/`sha256`, added `chat_attachments.thumbnail_object_key`).
   - Upgraded `UploadObjectStorageImpl` with OkHttp Keep-Alive (`ConnectionPool(10, 30s)`), `UploadObjectArgs`, `writeWithTags` (`status=temp`), `clearTags`, `setTags`, `readRange(0, 8192)`, S3 Server-Side `copyObjectWithTags`, `presignGetUrl`, and 1-day `ensureLifecycleRules`.
   - Retired `MediaObjectCleanupWorker`, `ClamAvMediaVirusScanner`, `TikaMediaMimeDetector`, and `ImageRenditionProcessorImpl`.
2. **Backend Sync Fast-Path (`IMAGE` & `FILE`), Batch Init & N+1 Fix (Phase 2):**
   - Created DIP interfaces + implementations: `ImageMagicByteDetector` (12-byte RAM check), `FileHeaderSecurityValidator` (8 KB `Range` GET RAM check), `ImageFastPathProcessor` (`LibvipsImageProcessorImpl` with `VIPS_BLOCK_UNTRUSTED=1`, ≤ 40 MP guard, WebP CDR), `UploadRateLimiter` (`RedisUploadRateLimiterImpl`), and `MediaObjectTagSyncService` (parallel Virtual Thread S3 tag sync on `afterCommit`).
   - Added batch `POST /api/v1/media/init-uploads` with embedded POST Policy credentials, removed `userRepository.lockForChatQuota` and `MediaObject(SOURCE)` writes, and made `sourceSha256` optional across all 3 kinds.
   - Sync `/confirm` for `IMAGE` (`Semaphore(4)`) and `FILE` (S3 `copyObjectWithTags`) returns `200 OK (READY)` immediately with 0 RabbitMQ/ClamAV/Tika.
   - Eliminated N+1 queries in `MediaListingBindingServiceImpl`, `MediaAvatarBindingServiceImpl`, `MediaChatBindingServiceImpl`, and `UploadSessionReaper`.
   - Added Presigned GET URL delivery for `ChatAttachmentResponse` (`mediaUrl`, `thumbnailUrl`), `GET /api/v1/chat/attachments/{id}/url`, and `GET /api/v1/listings/{post}/media/{asset}/url`.
3. **Backend Video-Only Queue, Smart Faststart Remux & STOMP Push (Phase 3):**
   - Removed `media.light` queue in `MediaRabbitConfiguration`; kept ONLY `media.video` (+ `media.dead`) with immediate `afterCommit` outbox dispatch (`MediaOutboxDispatcher`).
   - Upgraded `VideoRenditionProcessorImpl` with Smart Faststart Remux (`-c copy -movflags +faststart` for H.264/AAC ≤ 1080p), immediate `tmpfs` source cleanup, and `thumbnail.webp` output; eliminated duplicate `ORIGINAL` video storage in Chat.
   - Eliminated N+1 lock loop in `MediaJobLeaseServiceImpl` and wired `StompMediaStatusNotifier` pushing `/user/queue/media-status`.
4. **Frontend Listing, Avatar & Chat Inline UX (Phases 4–5):**
   - Dropped client-side SHA-256 across all 3 types; added `mediaStatusBus` (STOMP `/user/queue/media-status`), batch `initUploadsBatch()`, 4-slot concurrency pool, `OffscreenCanvas` WebP pre-compression, and `CircularUploadProgress`.
   - Upgraded `MediaDropzoneUploader`, `ListingDetailPage` (Presigned file download), `ChatFileService`, `ChatFiles`, `ChatWindow` (`multiple`, `Ctrl+V` paste, optimistic inline Image/Video bubbles + circular progress rings, inline `<img>` + `ChatImageLightbox`, inline `<video>` progressive Range streaming, Presigned File download, and hid images/videos from `"Đã gửi file"` bar).

## Verification Evidence
- Backend: `cd backend && ./mvnw test -B` → **25 tests run, 0 failures, 0 errors, 0 skipped**.
- Frontend: `cd frontend && npm run lint && npm run build` → **0 lint errors, production build succeeded in 360ms**.

## Runtime Prerequisite Note
- Dev host requires `sudo apt install libvips-tools ffmpeg` to run `vipsthumbnail`/`vipsheader`/`ffmpeg` locally; Docker prod image installs both automatically via `backend/Dockerfile`.
