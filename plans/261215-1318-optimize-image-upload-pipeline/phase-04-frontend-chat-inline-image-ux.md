---
phase: 4
title: "Phase 4: Frontend Listing & Avatar UX (Image, Video & File)"
status: todo
priority: P1
effort: 5h
dependencies: [2, 3]
---

# Phase 4: Frontend Listing & Avatar UX (Image, Video & File)

## Overview

Upgrade Listing and Avatar media uploads on the frontend across **Image, Video, and File**: remove client-side SHA-256 completely, batch `init-uploads` with embedded POST credentials, pre-compress oversized images to WebP via `OffscreenCanvas`, enforce a 4-item concurrency cap for images, complete `IMAGE` & `FILE` immediately on sync `/confirm` (0 polling), subscribe to STOMP `/user/queue/media-status` for `VIDEO` (with 5s fallback poll), render immediate optimistic previews with circular SVG progress rings, and switch Listing file downloads to Presigned GET URLs.

## Files to Create / Modify

- Create: `frontend/src/components/media/CircularUploadProgress.tsx`
- Create: `frontend/src/service/media/mediaStatusBus.ts`
- Modify: `frontend/src/types/media.types.ts`
- Modify: `frontend/src/api/mediaUploadApi.ts`
- Modify: `frontend/src/service/media/mediaCrypto.ts`
- Modify: `frontend/src/service/media/MediaUploadManager.ts`
- Modify: `frontend/src/hooks/useChatSocket.ts` (or STOMP subscriber setup to forward `/user/queue/media-status` into `mediaStatusBus`)
- Modify: `frontend/src/components/media/MediaDropzoneUploader.tsx`
- Modify: `frontend/src/pages/EditProfilePage.tsx`
- Modify: `frontend/src/pages/ListingDetailPage.tsx` (use Presigned GET URL for listing file download)

## Requirements

- [x] `computeFileSha256` is **not** called anywhere in `MediaUploadManager` (removed for `IMAGE`, `VIDEO`, and `FILE`).
- [x] `mediaUploadApi.initUploadsBatch()` calls `POST /api/v1/media/init-uploads`; `MediaUploadStatusResponse` includes optional `credentials`.
- [x] `optimizeListingImage()` outputs `image/webp` (`0.85`, fallback `image/jpeg`) only when `longest > 1920` or `file.size > 1.5 MiB` using `OffscreenCanvas` when supported.
- [x] `MediaUploadManager`:
  - Displays selected images and videos immediately with `ObjectURL` preview.
  - Batches `initUploadsBatch()` for newly dropped files (1 HTTP call for up to 15 files).
  - Uses a 4-slot concurrency pool for direct uploads and embedded `credentials` (skipping `/upload-credentials` for POST mode).
  - Completes `IMAGE` & `FILE` immediately when `confirmUpload()` returns `status === 'READY'` (0 polling, auto-retries 503 up to 2 times).
  - For `VIDEO` (`status === 'PROCESSING'`), listens to `mediaStatusBus` (fed by STOMP `/user/queue/media-status`) with a 5s fallback poll if WebSocket is disconnected.
- [x] `MediaDropzoneUploader.tsx` & `EditProfilePage.tsx` overlay `CircularUploadProgress` directly onto each image/video preview tile (0–100% determinate ring while uploading, smooth spinner while confirming/processing, `X` cancel, and inline Retry button on failure).
- [x] `ListingDetailPage.tsx` downloads general `FILE` attachments via `GET /api/v1/listings/{postId}/media/{assetId}/url` (Presigned GET URL opening/downloading straight from S3/MinIO).

## Implementation Steps

1. **Types, API & Media Status Bus (`media.types.ts`, `mediaUploadApi.ts`, `mediaStatusBus.ts`):**
   - Make `sourceSha256?: string | null` optional; add `credentials?: UploadCredentialsResponse | null` to `MediaUploadStatusResponse`.
   - Add `initUploadsBatch()` and `getListingFileDownloadUrl(postId, assetId)` to `mediaUploadApi.ts`.
   - Create lightweight pub/sub `mediaStatusBus` (`onStatus(uploadId, cb)`) and subscribe to `/user/queue/media-status` inside the existing STOMP client (`useChatSocket.ts` / `ChatRealtimeProvider.tsx`).
2. **Client Image Pre-optimization (`mediaCrypto.ts`):**
   - Switch `optimizeListingImage` target threshold to `1.5 MiB` and output `image/webp` via `OffscreenCanvas` (fallback `<canvas>` → JPEG).
3. **Upload Manager Refactor (`MediaUploadManager.ts`):**
   - Remove `computeFileSha256` calls.
   - Add 4-slot concurrency limiter for direct uploads.
   - Batch `initUploadsBatch()` when multiple files are added; skip `getCredentials()` if `initRes.credentials` is already present.
   - After `confirmUpload()`: if `status === 'READY'`, finish immediately; if `PROCESSING` (Video), await `mediaStatusBus` event with 5s fallback poll.
4. **Circular Progress UI & Presigned Listing File Download (`CircularUploadProgress.tsx`, `MediaDropzoneUploader.tsx`, `EditProfilePage.tsx`, `ListingDetailPage.tsx`):**
   - Build reusable `CircularUploadProgress` (SVG circular ring, determinate `0..1` + indeterminate spinner + `%` label).
   - Upgrade `MediaDropzoneUploader.tsx` to render an immediate visual grid of image/video thumbnails with `CircularUploadProgress` overlay.
   - Update `ListingDetailPage.tsx` file download handler to fetch Presigned GET URL and trigger direct browser download (`<a href={url} download>`).

## Todo

- [x] Update `media.types.ts` and `mediaUploadApi.ts` (batch init, embedded credentials, presigned listing file URL)
- [x] Create `mediaStatusBus.ts` and subscribe to `/user/queue/media-status` in STOMP client
- [x] Update `mediaCrypto.ts` (`OffscreenCanvas` WebP pre-compress > 1920px / > 1.5 MiB)
- [x] Refactor `MediaUploadManager.ts` (drop SHA-256, batch init, 4-slot pool, sync confirm for Image/File, STOMP wait for Video)
- [x] Create `CircularUploadProgress.tsx` and upgrade `MediaDropzoneUploader.tsx`, `EditProfilePage.tsx`, `ListingDetailPage.tsx`

## Verification

- `cd frontend && npm run lint && npm run build`
- Network check on Listing upload of 10 images + 1 video + 1 PDF: 1 `init-uploads` call, 0 `/upload-credentials` calls for POST items, 0 polling for images & PDF, instant STOMP `READY` for video.

## Success Criteria

- Listing & Avatar uploads show instant previews with circular progress rings, execute cleanly without SHA-256 or polling overhead, and Listing file downloads stream directly from S3/MinIO.
