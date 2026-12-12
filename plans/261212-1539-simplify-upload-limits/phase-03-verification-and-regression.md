---
phase: 3
title: "Phase 3: Kiểm thử & Xác minh Hồi quy"
status: pending
priority: P1
effort: "1h"
dependencies: [1, 2]
---

# Phase 3: Kiểm thử & Xác minh Hồi quy

## Goal
Xác minh toàn bộ test tự động BE/FE xanh và kiểm tra thực tế các biên mới (15 media/bài đăng, không còn lỗi `UPLOAD_QUOTA_EXCEEDED`, vẫn giữ chặn kích thước từng file).

## Files to Create / Modify
- Verify only (cập nhật unit test nếu có test cũ assert giới hạn 5 media hoặc quota).

## Requirements
- [x] Toàn bộ test Backend (`./mvnw test -B && ./mvnw compile -B`) pass 100%.
- [x] Toàn bộ lint & build Frontend (`npm run lint && npm run build`) pass 0 lỗi.
- [x] Kịch bản `k6-heavy-media.js` chạy không còn bị `4002 - MEDIA_CONFLICT` do `UPLOAD_QUOTA_EXCEEDED`, trong khi `00_Boundary_Checks` (fileSize=0, ảnh >10MiB, video >100MiB, `.exe`) vẫn pass 100%.

## Implementation Steps
1. **Chạy kiểm tra tự động:**
   ```bash
   cd backend && ./mvnw test -B && ./mvnw compile -B
   cd frontend && npm run lint && npm run build
   ```
2. **Kiểm tra không còn vết `UPLOAD_QUOTA_EXCEEDED` hay hardcode `> 5` media:**
   ```bash
   grep -rn "UPLOAD_QUOTA_EXCEEDED" backend/src/main/java/
   ```
3. **Xác minh thực tế sau khi deploy:**
   - Tạo bài đăng với **15 ảnh/video** → thành công; thử thêm tệp thứ **16** → bị chặn.
   - Chạy lại `k6-heavy-media.js` (upload ảnh + video `/tmp/test.mp4`) → xác nhận `image_upload_success` và `video_upload_success` đạt tỷ lệ cao, không bị chặn quota ngày/phút/đồng thời.

## Todo
- [x] Chạy `./mvnw test -B && ./mvnw compile -B` (Backend)
- [x] Chạy `npm run lint && npm run build` (Frontend)
- [x] Kiểm tra tạo tin 15 media và chạy lại `k6-heavy-media.js` sau khi deploy

## Verification
- `cd backend && ./mvnw test -B && ./mvnw compile -B`
- `cd frontend && npm run lint && npm run build`

## Success Criteria
- Toàn bộ build, lint, unit test BE/FE pass.
- Upload liên tục không còn vướng quota ngày/phút/đồng thời; giới hạn kích thước file và giới hạn 15 media/bài đăng hoạt động chính xác.
