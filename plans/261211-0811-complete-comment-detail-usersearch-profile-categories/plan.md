---
title: "Hoàn thiện Comment, Chi tiết bài đăng, Tìm kiếm người dùng, Profile & Categories 2 cấp"
description: "Kế hoạch triển khai 6 phase cho 5 hạng mục: bình luận tối đa 3 cấp lazy-load từng tầng kiểu Facebook, xem & quản lý chi tiết bài đăng, tìm kiếm người dùng (PostgreSQL unaccent+pg_trgm trong CommunitySidebar), hồ sơ cá nhân kèm upload avatar qua media pipeline, và tinh gọn danh mục 2 cấp."
status: completed
priority: P1
effort: "3-4d"
tags: [backend, frontend, comments, listings, user-search, profile, categories, media]
created: 2026-12-11
---

# Hoàn thiện Comment, Chi tiết bài đăng, Tìm kiếm người dùng, Profile & Categories 2 cấp

## Overview

Hoàn thiện đồng bộ Backend (Spring Boot 3.4 / PostgreSQL / Flyway / MinIO Media Pipeline) và Frontend (React 19 / TypeScript / Tailwind 4 / React Query) cho 5 hạng mục đã chốt trong `/ak-brainstorm`, đồng thời vá các lỗi hợp đồng API đang tồn tại (`PageResponse.items`, ngược `hasNext`, chủ bài xem bài `HIDDEN` bị 404).

## Accepted Scope & Decisions

- **User Search:** PostgreSQL `unaccent` + `pg_trgm` GIN index (`GET /api/v1/users/search`), không lộ `email`, đặt UI trong thẻ **Kết nối cộng đồng** (`CommunitySidebar.tsx`).
- **Comments:** Tối đa **3 cấp (`depth = 0, 1, 2`)** + **Lazy-load từng tầng** (giống Facebook): mở trang chi tiết chỉ load comment gốc + `replyCount`; bấm `"Xem N câu trả lời"` mới tải con trực tiếp + `replyCount` của tầng đó (`GET /{commentId}/replies`). Reply ở tầng 2 giữ nguyên `depth = 2` kèm `reply_to_author_id` (`@Tên`). Xóa comment cha còn con sẽ hiện placeholder mờ *"Bình luận này đã bị xóa"*. Ngoài Home (`ListingCard`): chỉ hiện `commentCount` (bấm vào sang chi tiết) + giữ ô viết bình luận nhanh và **chỉ hiện bình luận do chính họ vừa nhập**, không tải comment người khác.
- **Avatar Upload:** Tái sử dụng pipeline Media Upload hiện có (`purpose = LISTING`, public bucket, ClamAV scan) + thêm cột `avatar_user_id` trên `media_uploads` để `UploadSessionReaper` không xóa nhầm avatar đang dùng.
- **Profile Schema:** Giữ nguyên bảng `users` (không thêm `bio`).
- **Categories:** Tinh gọn về 2 cấp tổng quát (6 nhóm cha, 16 nhóm con), remap an toàn `market_posts.category_id` trước khi dọn mục chi li.

## Phases

| # | Phase | Status |
|---|-------|--------|
| 1 | [Database Migrations, Categories 2-Level & API Contract Fixes](./phase-01-start.md) | Pending |
| 2 | [Backend: 2-Level Comments, Listing Detail Owner Access & User Search](./phase-02-backend-comments-listing-user-search.md) | Pending |
| 3 | [Backend: Profile Stats, School Update & Avatar Media Binding](./phase-03-backend-profile-and-avatar-media.md) | Pending |
| 4 | [Frontend: Threaded Comments UI & Listing Detail Upgrade](./phase-04-frontend-comments-and-listing-detail.md) | Pending |
| 5 | [Frontend: Community Sidebar User Search & Profile Management](./phase-05-frontend-user-search-and-profile.md) | Pending |
| 6 | [End-to-End Verification, Risk Audit & CI Readiness](./phase-06-verification-and-ci-readiness.md) | Pending |

## Risk Register Summary

| Mức độ | Rủi ro trọng tâm | Phase xử lý | Cách khắc phục chính |
|---|---|---|---|
| **Cao** | `UploadSessionReaper` xóa nhầm avatar sau khi session hết hạn | Phase 1 & 3 | Thêm `media_uploads.avatar_user_id` + cập nhật `UploadSessionReaper.isBound()` & chặn cross-bind với listing |
| **Cao** | `DELETE` category làm mất `market_posts` qua `ON DELETE CASCADE` | Phase 1 | Remap `market_posts.category_id` sang danh mục 2 cấp đích trước khi dọn lá thừa; không xóa node còn tham chiếu |
| **Cao** | PostgreSQL từ chối tạo GIN index trên `unaccent()` (không `IMMUTABLE`) | Phase 1 | Tạo wrapper `immutable_unaccent(text)` trước `V18` `CREATE INDEX CONCURRENTLY` + `.sql.conf` |
| **Trung bình** | Lộ email / user bị khóa (`BLOCKED`/`SUSPENDED`) qua User Search | Phase 2 | Query cứng `status = 'ACTIVE'`, DTO riêng không có `email`, kiểm soát `SecurityConfig` rõ ràng |
| **Trung bình** | Chỉnh sửa tin đăng trên FE bị lỗi xung đột `version` (BR-08) | Phase 4 | Truyền `post.version`, bắt lỗi 400/409 và hiển thị nút "Tải lại dữ liệu mới nhất" |

## Success Criteria

- [ ] Toàn bộ migration `V17`–`V19` chạy sạch trên PostgreSQL, tuân thủ Flyway Expand-and-Contract CI guard.
- [ ] Comment 3 cấp (`depth 0..2`) lazy-load từng tầng hoạt động đúng (2 query phẳng mỗi lần mở, không N+1/đệ quy DB), hỗ trợ tạo/trả lời/sửa/xóa (placeholder khi còn con); Home `ListingCard` hiển thị đúng `commentCount` và chỉ hiện comment chính chủ vừa nhập tại chỗ.
- [ ] Chủ bài xem và bật lại được bài `HIDDEN`; sửa tin (Optimistic Locking) và đánh dấu đã bán chạy end-to-end; có Lightbox và tin khác của người bán.
- [ ] Tìm kiếm người dùng không dấu/có dấu hoạt động trong `CommunitySidebar`, không lộ email, mở hồ sơ & nhắn tin trực tiếp.
- [ ] Trang Profile hiển thị đúng tin đăng theo tab trạng thái, thống kê đủ cho chính chủ, đổi tên/trường/avatar qua media pipeline thành công.
- [ ] `./mvnw compile -B`, `./mvnw test`, `npm run lint`, và `npm run build` đều pass.

<!-- slug: complete-comment-detail-usersearch-profile-categories -->
