---
phase: 6
title: "Phase 6: End-to-End Verification, Risk Audit & CI Readiness"
status: todo
priority: P1
effort: "3h"
dependencies: [1, 2, 3, 4, 5]
---

# Phase 6: End-to-End Verification, Risk Audit & CI Readiness

## Goal

Kiểm chứng toàn diện cả 5 hạng mục bằng automated build/lint/test, chạy thử Flyway migrations trên PostgreSQL thật, kiểm tra CI Expand-and-Contract guard, và rà soát toàn bộ kịch bản rủi ro trước khi bàn giao.

## Files to Create / Modify

- Create / Update: Backend unit & slice tests dưới `backend/src/test/java/com/chosinhvien/backend/` cho:
  - Comment 3-level lazy-load (`depth 0..2`, reply ở tầng 2 giữ `depth = 2` + `replyToAuthor`), edit/delete authorization, placeholder khi xóa node còn con, và chặn comment trên bài `HIDDEN`
  - `searchAndFilterListings` batch-load `commentCount` chuẩn từ DB
  - `getListingDetail` cho phép chính chủ xem bài `HIDDEN`, chặn người lạ `404`
  - `MediaAvatarBindingServiceImpl` + `UploadSessionReaper.isBound()` bảo vệ avatar
  - `AccountServiceImpl.searchUsers` không trả `email` và chỉ trả user `ACTIVE`

## Architecture & Verification Strategy

1. **Database & Flyway Check:**
   - Chạy `docker compose -f docker-compose.dev.yml up -d` và khởi động backend (`./mvnw spring-boot:run`).
   - Xác nhận Flyway áp dụng `V17`, `V18` (non-transactional `CONCURRENTLY`), `V19` không lỗi và Hibernate `ddl-auto: validate` pass.
   - Kiểm tra trực tiếp DB: cây `categories` chỉ còn đúng 2 cấp (`SELECT COUNT(*) FROM categories c JOIN categories p ON c.parent_id = p.id WHERE p.parent_id IS NOT NULL` = `0`), không còn `market_posts` nào mồ côi.
   - Nếu có bài đăng cũ từng thuộc `TEXTBOOK_ENG`, chạy sync ES (`ListingSyncRunner` / `sync_es.py`) để cập nhật `categoryId`.
2. **CI Guard Verification:**
   - Kiểm tra các file `V17`, `V18`, `V19` không vi phạm Flyway Expand-and-Contract guard trong `.github/workflows/ci.yml` (không `DROP TABLE`/`DROP COLUMN`/`RENAME`/`ALTER TYPE`).
   - Chạy `cd backend && ./mvnw compile -B && ./mvnw test`.
   - Chạy `cd frontend && npm run lint && npm run build`.
3. **Manual E2E Checklist (5 modules):**
   - **Categories:** Sidebar hiển thị 6 nhóm cha + 16 nhóm con gọn gàng; form đăng tin & sửa tin chọn đúng danh mục 2 cấp; lọc theo cha vẫn ra bài thuộc con.
   - **Comment & Home Card:** Ngoài Home chỉ hiện đúng `commentCount` (không gọi `GET /comments`), gửi comment nhanh trên card chỉ hiện duy nhất comment mình vừa nhập; vào Detail chỉ load tầng 0 + `replyCount` → bấm mở tầng 1 → bấm mở tầng 2 → reply ở tầng 2 giữ tầng 2 kèm `@Tên` → xóa comment cha còn con hiện placeholder *"Bình luận này đã bị xóa"* → sửa/xóa comment không có con.
   - **Listing Detail:** Xem ảnh qua Lightbox → bấm Ẩn tin (không bị 404) → Hiện lại tin → Sửa giá/tiêu đề → Đánh dấu đã bán → xem mục Tin khác của người bán.
   - **User Search:** Tìm tên không dấu trong `CommunitySidebar` → lọc theo trường → click mở profile & click mở chat → kiểm tra Network tab xác nhận response không chứa `email`.
   - **Profile:** Chính chủ thấy 3 thẻ thống kê & 3 tab (`Đang bán / Đã bán / Đã ẩn`); đổi tên + đổi trường + upload avatar mới qua media pipeline → đợi > 60s để `UploadSessionReaper` chạy 1 chu kỳ → F5 xác nhận avatar vẫn hiển thị bình thường.

## Risk Assessment & Mitigations

| Rủi ro | Mức độ | Cách khắc phục |
|---|---|---|
| **Bài viết trên môi trường staging/prod bị lệch `categoryId` giữa Postgres và ES sau `V19`** | Trung bình | Ghi rõ bước re-sync ES trong release checklist sau khi deploy `V19`. |
| **Avatar bị xóa bởi `UploadSessionReaper` sau 1 chu kỳ chạy 60 giây** | Cao | Bắt buộc có cả unit test cho `UploadSessionReaper.isBound()` lẫn bước test tay đợi 1 chu kỳ reaper trong checklist E2E. |
| **Hồi quy (regression) ở các luồng cũ (Chat, Media upload bài đăng)** | Trung bình | Chạy lại luồng tạo tin đăng có đính kèm ảnh/video và mở chat 1-1 từ `ListingDetailPage` & `CommunitySidebar` để chắc chắn không bị ảnh hưởng. |

## Todo

- [ ] Viết unit tests backend cho Comment 2-level, Listing `HIDDEN` owner access, Avatar binding/reaper, User search privacy
- [ ] Chạy Flyway `V17`–`V19` trên dev Postgres và kiểm tra dữ liệu categories 2 cấp
- [ ] Chạy `./mvnw compile -B`, `./mvnw test`, `npm run lint`, `npm run build`
- [ ] Thực hiện checklist E2E cho cả 5 hạng mục (bao gồm kiểm tra `UploadSessionReaper` với avatar)

## Success Criteria & Verification

- `cd backend && ./mvnw compile -B && ./mvnw test` pass 100%.
- `cd frontend && npm run lint && npm run build` pass 100%.
- Toàn bộ checklist E2E và CI Flyway guard đều đạt.
