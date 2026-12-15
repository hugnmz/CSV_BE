---
phase: 5
title: "Phase 5: Frontend Chat Inline Image & Video UX + Presigned File Download"
status: todo
priority: P1
effort: 7h
dependencies: [2, 3, 4]
---

# Phase 5: Frontend Chat Inline Image & Video UX + Presigned File Download

## Overview

Transform the Chat media experience for **Image, Video, and File**: display **optimistic inline Image & Video bubbles with circular progress rings** directly inside the chat thread on upload (removing `"Đã gửi file"` from `ChatFileTransfers`), support multi-file selection and `Ctrl+V` image paste, eliminate client SHA-256 and P2P hash mismatch for re-encoded WebP images / remuxed MP4 videos, render received/reloaded **Images inline with Lightbox**, render received/reloaded **Videos inline (`<video controls preload="metadata">` streaming `moov` → `mdat` via Presigned GET URL)**, and download Chat `FILE`s via Presigned GET URLs.

## Files to Create / Modify

- Create: `frontend/src/components/chat/ChatImageLightbox.tsx`
- Modify: `frontend/src/api/chatAttachmentApi.ts`
- Modify: `frontend/src/stores/fileTransferStore.ts`
- Modify: `frontend/src/service/chat/ChatFileService.ts`
- Modify: `frontend/src/components/chat/ChatFiles.tsx`
- Modify: `frontend/src/components/chat/ChatWindow.tsx`

## Requirements

- [x] `ChatAttachment` includes `mediaUrl?: string | null` and `thumbnailUrl?: string | null`; `chatAttachmentApi.getUrl(id, signal)` refreshes Presigned GET URLs.
- [x] `FileTask` in `fileTransferStore.ts` includes `mediaKind?: 'IMAGE' | 'VIDEO' | 'FILE'`, `previewUrl?: string | null`, and `file?: File` (for 1-click retry).
- [x] `ChatFileButton` supports `multiple` selection; `ChatWindow.tsx` supports `Ctrl+V` pasting of clipboard images.
- [x] **Optimistic Inline Bubbles in `ChatWindow.tsx`:**
  - Active `IMAGE` and `VIDEO` upload tasks render directly inside the message list as right-aligned **Optimistic Media Bubbles** using `URL.createObjectURL(file)` + `CircularUploadProgress` overlay (0–100% during upload, spinner during confirm/remux) + `X` cancel + Retry button on error.
  - `ChatFileTransfers` filters out `IMAGE` and `VIDEO` tasks (only shows `FILE` transfers — no more `"Đã gửi file"` banner for images/videos).
- [x] **Chat Upload Flow (`ChatFileService.ts`):**
  - Removes client-side SHA-256 for **all** Chat uploads (`IMAGE`, `VIDEO`, `FILE`).
  - Reuses active chat `UploadSession` per conversation (avoids creating a new session on every single image).
  - Uses embedded `credentials` from `initUpload` (0 `/upload-credentials` calls for POST mode).
  - `IMAGE` & `FILE` finish immediately on sync `/confirm` (`READY`, 0 polling); `VIDEO` waits on `mediaStatusBus` (STOMP `/user/queue/media-status`, 5s fallback poll).
  - Skips pre-encode `sha256`/`sizeBytes` mismatch assertion and skips `peerRuntime.offerFile` for `IMAGE` and `VIDEO` (keeping optional P2P only for `FILE` if desired, or downloading `FILE` cleanly via Presigned GET URL).
  - Hands off `previewUrl` via in-memory `chatMediaPreviewCache` (`attachmentId → objectUrl`) so switching from optimistic bubble to persisted message has **zero flicker**.
- [x] **Inline Media Rendering (`ChatAttachmentMessage` in `ChatFiles.tsx`):**
  - **`IMAGE`:** Checks `chatMediaPreviewCache` first; else lazy-loads metadata (`IntersectionObserver`) → renders rounded `<img src={mediaUrl} loading="lazy">` inline (auto-refreshes presigned URL once on `onError`), clicking opens `ChatImageLightbox` (+ download button).
  - **`VIDEO`:** Lazy-loads metadata (`IntersectionObserver`) → renders inline `<video controls playsInline preload="metadata" poster={thumbnailUrl} src={mediaUrl}>` directly inside the chat bubble (fetches `moov` first via HTTP `Range` and plays progressively as `mdat` bytes arrive, auto-refreshes URL on expiry).
  - **`FILE`:** Renders clean compact file card with filename, size, and 1-click direct download via Presigned GET URL (`Content-Disposition: attachment`).

## Implementation Steps

1. **API & Store (`chatAttachmentApi.ts`, `fileTransferStore.ts`):**
   - Add `mediaUrl?: string | null` and `thumbnailUrl?: string | null` to `ChatAttachment`; add `getUrl(id, signal)`.
   - Extend `FileTask` with `mediaKind`, `previewUrl`, `file` and add `chatMediaPreviewCache` helper (revoking old URLs on `stop()`).
2. **Chat Upload Service (`ChatFileService.ts`):**
   - Remove `computeFileSha256` calls.
   - Cache active `UploadSession` per `conversationId` (with TTL refresh).
   - For `IMAGE`: optional `optimizeListingImage` → `initUpload` (embedded credentials) → Direct POST → sync `confirmUpload` (`READY`) → `chatAttachmentApi.get(id)` → save `previewUrl` in `chatMediaPreviewCache` → `chatOutboxService.sendAttachment()` → remove optimistic task.
   - For `VIDEO`: `initUpload` → Direct POST/Multipart → `confirmUpload` (`202`) → await `mediaStatusBus` (STOMP + 5s fallback) → `chatAttachmentApi.get(id)` → save `previewUrl` → `sendAttachment()`.
   - For `FILE`: `initUpload` → Direct POST/Multipart → sync `confirmUpload` (`READY`) → `chatAttachmentApi.get(id)` → `sendAttachment()`.
   - Add `retry(id)` for failed image/video tasks.
3. **Inline Bubbles, Lightbox & Video Player (`ChatWindow.tsx`, `ChatFiles.tsx`, `ChatImageLightbox.tsx`):**
   - Create `ChatImageLightbox.tsx` (full-screen overlay, `Esc` close, download button).
   - Update `ChatFileButton` (`multiple`) and `ChatWindow.tsx` (`onPaste` clipboard image support + render `IMAGE`/`VIDEO` active tasks inline as optimistic bubbles with `CircularUploadProgress`).
   - Filter `IMAGE`/`VIDEO` out of `ChatFileTransfers`.
   - Upgrade `ChatAttachmentMessage` to branch cleanly by media type (`IMAGE` → inline `<img>` + Lightbox; `VIDEO` → inline `<video controls preload="metadata" poster={thumbnailUrl} src={mediaUrl}>`; `FILE` → file card with Presigned GET download).

## Todo

- [x] Update `chatAttachmentApi.ts` and `fileTransferStore.ts` with `mediaUrl`, `thumbnailUrl`, `mediaKind`, `previewUrl`
- [x] Refactor `ChatFileService.ts` (drop SHA-256, reuse chat session, sync Image/File confirm, STOMP Video wait, zero-flicker preview cache, `retry()`)
- [x] Create `ChatImageLightbox.tsx`
- [x] Update `ChatWindow.tsx` (`Ctrl+V` paste + optimistic inline Image & Video bubbles with `CircularUploadProgress`)
- [x] Update `ChatFiles.tsx` (`multiple` picker, filter media out of `ChatFileTransfers`, inline `<img>` + inline `<video>` Range player + Presigned File download)

## Verification

- `cd frontend && npm run lint && npm run build`
- 2-account Chat E2E:
  - Send 3 images + paste screenshot (`Ctrl+V`) → instant inline bubbles + circular rings → smooth transition with 0 flicker → receiver sees inline WebP images + Lightbox.
  - Send MP4 video → instant optimistic video bubble + progress ring → receiver sees `<video>` inline with poster and immediate progressive playback (`moov` → `mdat`).
  - Send PDF file → confirms in < 100ms → receiver downloads directly via Presigned GET URL.

## Success Criteria

- Chat displays Images and Videos inline both during upload (optimistic preview + progress ring) and after delivery (Presigned GET URLs + Lightbox / Range `<video>` streaming), with zero `"Đã gửi file"` banners for media.
