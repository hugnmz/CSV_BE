# 2026-12-15 — Plan: Optimize Media Upload Pipeline (Image, Video & File — Listing, Avatar & Chat)

## Plan Location
- `plans/261215-1318-optimize-image-upload-pipeline/plan.md`

## Summary of Decisions
- **Direct Upload Preserved for All 3 Types:** Browser uploads directly to `media-quarantine` via S3 POST Policy (≤ 10 MiB) or Multipart 5 MiB × 3 parallel (> 10 MiB) with **zero client-side SHA-256** and **batch `init-uploads` + embedded POST credentials** (Redis rate-limit replacing `lockForChatQuota`).
- **Sync Fast-Paths (`IMAGE` & `FILE`):**
  - `IMAGE`: `Semaphore(4)` on Virtual Threads → 12-byte RAM magic-byte check → `vipsheader` (≤ 40 MP) → `vipsthumbnail` (`VIPS_BLOCK_UNTRUSTED=1`, `autorot`, `[strip,Q=82]` WebP) → parallel PUT with `status=temp` → `200 OK (READY)` immediately (0 RabbitMQ, 0 `MediaJob`, 0 ClamAV/Tika, 0 polling).
  - `FILE`: 8 KB `Range` GET header check on RAM (blocks executables/scripts) → S3 Server-Side `copyObject` (`media-quarantine` → `chat-private` with `status=temp`, 0 bytes through Backend) → `200 OK (READY)` immediately; downloads via Presigned GET URL (`Content-Disposition: attachment`).
- **Video-Only RabbitMQ (`media.video`):** Removed `media.light` queue, ClamAV, Tika, and redundant Chat `ORIGINAL` video storage. Immediate `afterCommit` dispatch → `ffprobe` → **Smart Faststart Remux** (`-c copy -movflags +faststart` < 0.5s for H.264/AAC ≤ 1080p; `libx264` transcode fallback) + `thumbnail.webp` → STOMP `/user/queue/media-status` push.
- **Zero-Worker Cleanup & N+1 Fix:** Retired `MediaObjectCleanupWorker`; 1-day S3/MinIO Lifecycle cleans `media-quarantine` and `status=temp` tagged objects on `listing-images`/`chat-private` (tags cleared on bind, restored on delete). Eliminated N+1 DB queries across `MediaListingBindingServiceImpl`, `MediaAvatarBindingServiceImpl`, `UploadSessionReaper`, and `MediaJobLeaseServiceImpl`.
- **Inline Optimistic UX:** Immediate `ObjectURL` previews with circular SVG progress rings across Listing, Avatar, and Chat; inline Chat Images (+ Lightbox) and inline Chat `<video>` progressive Range streaming (`moov` → `mdat`) via Presigned GET URLs; removed `"Đã gửi file"` banner for images/videos; added multi-select and `Ctrl+V` paste in Chat.
