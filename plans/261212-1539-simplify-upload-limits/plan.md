---
title: "Đơn giản hóa giới hạn Upload Media (Bỏ quota ngày/phút/đồng thời, nâng tối đa 15 media/bài)"
description: "Loại bỏ toàn bộ quota upload theo tài khoản (1 GiB/ngày, 20 lần/phút, 5 upload đồng thời, quota chat attachment ngày và giới hạn 2 file đồng thời ở FE); chỉ giữ giới hạn kích thước từng file và nâng giới hạn đính kèm mỗi bài đăng từ 5 lên 15 media."
status: pending
priority: P1
effort: "3h"
tags: [media, upload, quota, listing, backend, frontend]
created: 2026-12-12
---

# Đơn giản hóa giới hạn Upload Media

## Overview

Đơn giản hóa toàn bộ luật giới hạn upload trên hệ thống Chợ Sinh Viên về đúng 2 quy tắc rõ ràng:
1. **Chỉ giới hạn kích thước & định dạng trên từng file** (Ảnh ≤ `10 MiB`, File ≤ `20 MiB`, Video ≤ `100 MiB`, Chat attachment ≤ `100 MiB`, chặn đuôi thực thi `.exe`/`.sh`... và quét ClamAV).
2. **Mỗi bài đăng giới hạn tối đa `15` tệp media** (nâng từ `5` → `15` đồng bộ cả Backend & Frontend).

### Danh sách đầy đủ các giới hạn upload bị loại bỏ
- **Media Upload Pipeline (`UploadInitStoreImpl`):**
  - `dailyBytes` (1 GiB / 24h / user)
  - `perMinute` (20 lượt `init-upload` / phút / user)
  - `activeUploads` (5 upload chạy song song / user)
- **Chat Attachment (`ChatAttachmentStateService`):**
  - `dailyBytes` (100 MiB / 24h / user) & `dailyFiles` (100 tệp / 24h / user)
- **Frontend Chat (`ChatFileService`):**
  - Giới hạn `this.uploads.size >= 2` (tối đa 2 file chat tải song song)

*(Vẫn giữ `UploadCapacityGuardImpl` bảo vệ hệ thống khi tổng backlog toàn server vượt `10,000` hoặc RabbitMQ outbox kẹt > 5 phút — không chặn người dùng bình thường.)*

## Constraints & Non-goals

- **Constraints:** Không đụng schema DB / Flyway migrations; giữ nguyên toàn bộ lớp bảo mật file (MIME Tika, chặn `.exe`, ClamAV scan, SHA-256 verification).
- **Non-goals:** Không thay đổi giới hạn kích thước từng file (10 / 20 / 100 MiB) hay thời gian TTL phiên upload (30 phút).

## Goals

| # | Goal | Priority |
|---|---|---|
| 1 | Bỏ toàn bộ quota upload per-user (ngày, phút, đồng thời) ở Media Pipeline & Chat Attachment Backend | P1 |
| 2 | Nâng giới hạn số media mỗi bài đăng từ `5` lên `15` đồng bộ Backend + Frontend, gỡ chặn 2 file đồng thời ở `ChatFileService` | P1 |
| 3 | Chạy full test BE, lint/build FE và xác minh bằng kịch bản upload stress | P1 |

## Phases

| # | Phase | Status |
|---|---|---|
| 1 | [Phase 1: Gỡ bỏ toàn bộ Upload Quota per-user ở Backend](./phase-01-start.md) | Pending |
| 2 | [Phase 2: Nâng giới hạn 15 Media/bài đăng (BE + FE) & Gỡ chặn Chat Upload](./phase-02-listing-media-limit-15.md) | Pending |
| 3 | [Phase 3: Kiểm thử & Xác minh Hồi quy](./phase-03-verification-and-regression.md) | Pending |

## Success Criteria

- [ ] Một tài khoản có thể upload liên tục không giới hạn số lượng/dung lượng trong ngày hoặc đồng thời mà không còn bị `4002 - MEDIA_CONFLICT` (`UPLOAD_QUOTA_EXCEEDED`).
- [ ] Bài đăng cho phép chọn và lưu tối đa **15 tệp media** (tệp thứ 16 bị chặn đúng ở cả FE và BE).
- [ ] Giới hạn kích thước từng file (`10 MiB` ảnh, `20 MiB` file, `100 MiB` video) và kiểm dịch ClamAV vẫn hoạt động nguyên vẹn.
- [ ] `./mvnw test -B && ./mvnw compile -B` và `npm run lint && npm run build` đều pass 100%.

<!-- slug: simplify-upload-limits -->
