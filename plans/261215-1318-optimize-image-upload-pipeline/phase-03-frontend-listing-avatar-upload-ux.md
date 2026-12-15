---
phase: 3
title: "Phase 3: Backend Video Pipeline (media.video Only, Smart Faststart Remux & STOMP Push)"
status: todo
priority: P1
effort: 6h
dependencies: [1, 2]
---

# Phase 3: Backend Video Pipeline (media.video Only, Smart Faststart Remux & STOMP Push)

## Overview

Streamline the asynchronous RabbitMQ pipeline exclusively for **`UploadKind.VIDEO`**: delete the `media.light` queue, dispatch `media.video` immediately on `afterCommit` (no 1s Outbox lag), upgrade `VideoRenditionProcessorImpl` with **Smart Faststart Remux (`-c copy -movflags +faststart` < 0.5s for H.264/AAC ≤ 1080p)** and WebP thumbnails, remove redundant Chat `ORIGINAL` video storage, push `READY`/`REJECTED`/`FAILED` over existing STOMP `/user/queue/media-status`, and remove N+1 locks in `MediaJobLeaseServiceImpl`.

## Files to Create / Modify

- Create: `backend/src/main/java/com/chosinhvien/backend/media/dto/response/MediaStatusEvent.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/MediaStatusNotifier.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/StompMediaStatusNotifier.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/config/MediaRabbitConfiguration.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/UploadConfirmStoreImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/worker/MediaOutboxRelay.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/worker/MediaJobWatchdog.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaSnapshotServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/VideoRenditionProcessorImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaJobProcessorImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaJobLeaseServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/model/VideoMeta.java`

## Requirements

- [x] `MediaRabbitConfiguration` removes `media.light` queue & binding; keeps **ONLY `media.video` + `media.dead`** (`concurrentConsumers = 1`, `prefetchCount = 1`, dedicated to video).
- [x] `UploadConfirmStoreImpl.confirm()` (now called only for `VIDEO`) creates `MediaJob` + `MediaOutbox` (`routingKey = media.video`) and triggers immediate RabbitMQ publish in `TransactionSynchronization.afterCommit()` (retaining `MediaOutboxRelay` as fallback if broker is temporarily unavailable).
- [x] `VideoMeta` records `width`, `height`, `durationMs`, `videoCodec`, `audioCodec` from `ffprobe`.
- [x] `VideoRenditionProcessorImpl`:
  - Validates duration ≤ 10 min and input resolution ≤ 4K.
  - **Smart Faststart Remux:** When `h264` video ≤ 1920x1080 and audio is `aac` (or absent), runs `ffmpeg -y -i source -c copy -movflags +faststart -map_metadata -1 display.mp4` (< 0.5s, ~0% CPU).
  - **Transcode fallback:** Otherwise runs `-c:v libx264 -preset veryfast -crf 24 -pix_fmt yuv420p -c:a aac -b:a 128k -movflags +faststart -map_metadata -1`.
  - Deletes `source.bin` from `tmpfs` immediately after `display.mp4` is created (critical to stay safely under 256 MB `/tmp` tmpfs!).
  - Extracts `thumbnail.webp` (`-c:v libwebp -q:v 78`, max edge 400px) instead of `thumbnail.jpg`.
  - Skips redundant full-file `computeSha256(display.mp4)` disk re-read (only hashes small `thumbnail.webp` or omits unnecessary video hash).
- [x] `MediaJobProcessorImpl`:
  - Removes Tika, ClamAV, and redundant `ORIGINAL` artifact for Chat videos — both Listing and Chat videos produce and upload **ONLY `display.mp4` (`+faststart`) + `thumbnail.webp`** in parallel with tag `status=temp`.
  - `MediaSnapshotServiceImpl.downloadVerified()` verifies `fileSize` match (and checks `sourceSha256` only if non-null).
- [x] `MediaJobLeaseServiceImpl.commitReady()` uses batch lock `objectRepository.lockAllByIdInOrderById(...)` (eliminates N+1 lock loop), updates `ChatAttachment` (`objectKey = display.mp4`, `thumbnailObjectKey = thumbnail.webp`, `contentType = video/mp4`, `sizeBytes = displaySize`, `state = AVAILABLE`), and triggers `MediaStatusNotifier.notifyStatus()` on `afterCommit` pushing `MediaStatusEvent` to `/user/queue/media-status` via `SimpMessagingTemplate`.

## Implementation Steps

1. **RabbitMQ Video-Only Cleanup (`MediaRabbitConfiguration.java`, `MediaJobWatchdog.java`):**
   - Remove `LIGHT_QUEUE`, `mediaLightQueue()`, `mediaLightBinding()`.
   - `mediaConsumerQueues` always returns `new String[]{VIDEO_QUEUE}`.
   - Update `MediaJobWatchdog` & `MediaJobLeaseServiceImpl.scheduleRetry()` to always route to `VIDEO_QUEUE`.
2. **Immediate `afterCommit` Outbox Dispatch (`UploadConfirmStoreImpl.java`, `MediaOutboxRelay.java`):**
   - Extract `dispatchAsync(UUID outboxId)` on `MediaOutboxRelay` (runs on Virtual Thread executor) and invoke it from `TransactionSynchronization.afterCommit()` inside `UploadConfirmStoreImpl.confirm()`.
3. **Smart Faststart Remux & `tmpfs` Safety (`VideoMeta.java`, `VideoRenditionProcessorImpl.java`):**
   - Extend `probe()` to parse `videoCodec` (`codec_name` of first video stream) and `audioCodec` (`codec_name` of first audio stream, nullable).
   - Add `canRemux(VideoMeta meta)` check (`"h264".equalsIgnoreCase(meta.videoCodec()) && meta.width() <= 1920 && meta.height() <= 1080 && (meta.audioCodec() == null || "aac".equalsIgnoreCase(meta.audioCodec()))`).
   - Run `-c copy -movflags +faststart -map_metadata -1` when `canRemux`, else transcode with `libx264`.
   - Delete `snapshot` file (`Files.deleteIfExists(snapshot)`) right after `display.mp4` finishes to free `tmpfs` space, then generate `thumbnail.webp` (`-c:v libwebp -q:v 78`).
4. **Streamlined Video Worker & Tagging (`MediaSnapshotServiceImpl.java`, `MediaJobProcessorImpl.java`):**
   - In `MediaSnapshotServiceImpl`: verify `total == upload.getSourceSize()`; only compare SHA-256 if `upload.getSourceSha256() != null`.
   - In `MediaJobProcessorImpl`: remove Tika/ClamAV steps and remove `ObjectRole.ORIGINAL` branch for Chat; upload `display.mp4` + `thumbnail.webp` in parallel via Virtual Threads calling `storage.writeWithTags(..., Map.of("status", "temp"))`.
5. **Batch Commit & STOMP Status Push (`MediaJobLeaseServiceImpl.java`, `StompMediaStatusNotifier.java`):**
   - Replace per-object `objectRepository.lock()` loop with batch `lockAllByIdInOrderById()`.
   - Update `ChatUploadBridgeImpl.ready()` to save both `primaryObject` (`display.mp4`) and `thumbnailObject` (`thumbnail.webp`) on `ChatAttachment`.
   - Implement `StompMediaStatusNotifier` calling `messagingTemplate.convertAndSendToUser(ownerId.toString(), "/queue/media-status", event)` inside `TransactionSynchronization.afterCommit()` on `commitReady()` and `failPermanent()`.

## Todo

- [x] Remove `media.light` queue from `MediaRabbitConfiguration.java` and route all async jobs to `media.video`
- [x] Add immediate `afterCommit` outbox dispatch in `UploadConfirmStoreImpl.java` & `MediaOutboxRelay.java`
- [x] Implement Smart Faststart Remux (`-c copy -movflags +faststart`), `tmpfs` source cleanup, and `thumbnail.webp` in `VideoRenditionProcessorImpl.java`
- [x] Remove ClamAV/Tika & Chat `ORIGINAL` video duplication in `MediaJobProcessorImpl.java`; upload video artifacts with `status=temp` tag
- [x] Eliminate N+1 lock loop in `MediaJobLeaseServiceImpl.java` and push STOMP `/user/queue/media-status` via `StompMediaStatusNotifier.java`

## Verification

- `cd backend && ./mvnw compile -B`
- Upload an H.264/AAC 1080p MP4 → verify logs/timing show Smart Remux completing in < 1s and STOMP event pushed immediately.
- Upload a WebM/HEVC video → verify transcode fallback produces `+faststart` H.264 MP4 + `thumbnail.webp`.

## Success Criteria

- RabbitMQ has only `media.video` (+ `media.dead`); H.264/AAC videos remux in < 0.5s with `+faststart`; Chat videos save `display.mp4` + `thumbnail.webp` without duplicating `ORIGINAL`; frontend receives instant STOMP status updates.
