---
phase: 1
title: "Phase 1: Database Migrations, Categories 2-Level & API Contract Fixes"
status: todo
priority: P1
effort: "4h"
dependencies: []
---

# Phase 1: Database Migrations, Categories 2-Level & API Contract Fixes

## Goal

Chuẩn bị nền tảng cơ sở dữ liệu an toàn theo Expand-and-Contract (`V17`–`V19`), tinh gọn cây danh mục về 2 cấp tổng quát không mất dữ liệu bài đăng, và vá ngay các lỗi hợp đồng `PageResponse` đang làm rỗng danh sách bình luận và tin đăng trên Profile.

## Files to Create / Modify

- Create: `backend/src/main/resources/db/migration/V17__comments_reply_target_and_avatar_binding.sql`
- Create: `backend/src/main/resources/db/migration/V18__user_search_and_comment_indexes.sql`
- Create: `backend/src/main/resources/db/migration/V18__user_search_and_comment_indexes.sql.conf`
- Create: `backend/src/main/resources/db/migration/V19__simplify_two_level_categories.sql`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/service/impl/ListingServiceImpl.java` (sửa `hasNext(comments.isLast())` → `comments.hasNext()`)
- Modify: `frontend/src/api/listingApi.ts` (đọc `PageResponse.items`, `totalItems`, `hasNext` thay vì `content`)
- Modify: `frontend/src/api/accountApi.ts` (đọc `PageResponse.items`, `totalItems`, `totalPages` thay vì `content`/`totalElements`)
- Modify: `frontend/src/types/api.types.ts` (bổ sung type chuẩn `PageResponse<T>` dùng chung)

## Architecture & Data Flow

1. **Migration `V17` (Expand-only, trong transaction):**
   - `comments`: thêm `depth SMALLINT NOT NULL DEFAULT 0`, `reply_to_comment_id UUID REFERENCES comments(id) ON DELETE SET NULL`, và `reply_to_author_id UUID REFERENCES users(id) ON DELETE SET NULL`.
   - `media_uploads`: thêm `avatar_user_id UUID REFERENCES users(id) ON DELETE SET NULL` (không chạm `CHECK (purpose IN ('LISTING', 'CHAT'))` của `V14`).
   - Extensions: `CREATE EXTENSION IF NOT EXISTS unaccent;` và `CREATE EXTENSION IF NOT EXISTS pg_trgm;`.
   - Function: tạo `CREATE OR REPLACE FUNCTION immutable_unaccent(text) RETURNS text LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT AS $$ SELECT public.unaccent('public.unaccent', $1) $$;`.
2. **Migration `V18` + `V18.sql.conf` (`executeInTransaction=false`):**
   - `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_users_fullname_trgm ON users USING gin (immutable_unaccent(lower(full_name)) gin_trgm_ops);`
   - `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_comments_post_root_created ON comments (market_post_id, created_at DESC) WHERE parent_id IS NULL;`
   - `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_comments_parent_created ON comments (parent_id, created_at ASC) WHERE parent_id IS NOT NULL;`
   - `CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_media_uploads_avatar_user ON media_uploads (avatar_user_id) WHERE avatar_user_id IS NOT NULL;`
3. **Migration `V19` (Tinh gọn danh mục 2 cấp):**
   - Giữ 6 danh mục gốc (`TEXTBOOK`, `ELECTRONICS`, `HOME_APPLIANCES`, `VEHICLES`, `FASHION`, `STATIONERY`) và chuẩn hóa tên gọn gàng.
   - Đổi tên/gộp danh mục con về 16 nhóm tổng quát (2 cấp):
     - `TEXTBOOK`: `TEXTBOOK_GENERAL` (Đại cương), `TEXTBOOK_IT` (CNTT & Kỹ thuật — remap `TEXTBOOK_ENG` về đây), `TEXTBOOK_BIZ` (Kinh tế & Xã hội), `TEXTBOOK_LANG` (Ngoại ngữ & Luyện thi).
     - `ELECTRONICS`: `ELEC_LAPTOP` (Laptop & PC), `ELEC_PHONE` (Điện thoại & Tablet), `ELEC_ACCESSORY` (Phụ kiện & Linh kiện).
     - `HOME_APPLIANCES`: `HOME_KITCHEN` (Đồ nhà bếp), `HOME_FURNITURE` (Bàn ghế & Nội thất), `HOME_COOLING` (Đồ gia dụng khác).
     - `VEHICLES`: `VEHICLE_BIKE` (Xe đạp & Xe điện), `VEHICLE_MOTO` (Xe máy & Phụ kiện).
     - `FASHION`: `FASHION_UNIFORM` → đổi tên thành `Quần áo`, `FASHION_BAG` → đổi tên thành `Balo & Túi xách`, thêm `FASHION_SHOES` (`Giày dép`).
     - `STATIONERY`: `STAT_DRAWING` → đổi tên thành `Dụng cụ học tập`, `STAT_CALCULATOR` → đổi tên thành `Thiết bị hỗ trợ học tập`.
   - Remap `UPDATE market_posts SET category_id = ... WHERE category_id = ...` cho mọi danh mục bị gộp (`TEXTBOOK_ENG` → `TEXTBOOK_IT`) trước khi xóa dòng `TEXTBOOK_ENG` không còn tham chiếu.

## Implementation Steps

1. Tạo `V17__comments_reply_target_and_avatar_binding.sql` với các câu `ADD COLUMN IF NOT EXISTS`, `CREATE EXTENSION IF NOT EXISTS`, và `immutable_unaccent(text)`.
2. Tạo `V18__user_search_and_comment_indexes.sql` và `V18__user_search_and_comment_indexes.sql.conf` (`executeInTransaction=false`).
3. Tạo `V19__simplify_two_level_categories.sql`: `UPDATE` tên danh mục, `INSERT ... ON CONFLICT (code) DO NOTHING` cho `FASHION_SHOES`, remap `market_posts` từ `TEXTBOOK_ENG` → `TEXTBOOK_IT`, sau đó mới xóa `TEXTBOOK_ENG` (kèm điều kiện `WHERE NOT EXISTS (SELECT 1 FROM market_posts mp WHERE mp.category_id = categories.id)`).
4. Sửa `ListingServiceImpl.getComments` dòng 572: đổi `.hasNext(comments.isLast())` thành `.hasNext(comments.hasNext())` (hoặc dùng `PageResponse.of(...)`).
5. Định nghĩa `PageResponse<T>` chuẩn trong `frontend/src/types/api.types.ts` (`items`, `page`, `size`, `totalItems`, `totalPages`, `hasNext`, `hasPrevious`) và cập nhật `listingApi.ts` + `accountApi.ts`.

## Risk Assessment & Mitigations

| Rủi ro | Mức độ | Cách khắc phục |
|---|---|---|
| **PostgreSQL báo lỗi `functions in index expression must be marked IMMUTABLE`** khi tạo GIN index trên `unaccent()` | Cao | Bọc qua hàm `immutable_unaccent(text)` gọi `public.unaccent('public.unaccent', $1)` trong `V17` trước khi tạo index ở `V18`. |
| **CI Flyway Expand-and-Contract guard chặn migration** nếu dùng `DROP`/`ALTER TYPE` hoặc thiếu `.sql.conf` cho `CONCURRENTLY` | Cao | `V17` chỉ dùng `ADD COLUMN IF NOT EXISTS`; `V18` có `V18__...sql.conf` với `executeInTransaction=false`; `V19` chỉ `UPDATE`/`INSERT` và `DELETE` 1 bản ghi seed đã remap (không có `DROP TABLE`/`DROP COLUMN`). |
| **`ON DELETE CASCADE` trên `market_posts.category_id`** vô tình xóa bài đăng thật khi xóa category cũ | Cao | Luôn chạy `UPDATE market_posts SET category_id = ...` trước, và thêm guard `AND NOT EXISTS (SELECT 1 FROM market_posts ...)` vào câu `DELETE` category. |
| **Elasticsearch giữ `categoryId` cũ (`TEXTBOOK_ENG`)** sau khi chạy `V19` | Trung bình | Ghi rõ bước chạy sync ES (`sync_es.py` hoặc `ListingSyncRunner`) trong Phase 6 cho các bài thuộc `TEXTBOOK_ENG` (nếu có). |

## Todo

- [ ] Viết `V17__comments_reply_target_and_avatar_binding.sql`
- [ ] Viết `V18__user_search_and_comment_indexes.sql` và `.sql.conf`
- [ ] Viết `V19__simplify_two_level_categories.sql`
- [ ] Sửa bug `hasNext` trong `ListingServiceImpl.java`
- [ ] Chuẩn hóa `PageResponse<T>` trong `api.types.ts`, `listingApi.ts`, `accountApi.ts`

## Success Criteria & Verification

- Khởi động backend kết nối dev Postgres: Flyway migrate `V17`, `V18`, `V19` thành công không lỗi, Hibernate `ddl-auto: validate` pass.
- `cd backend && ./mvnw compile -B` thành công.
- `cd frontend && npm run lint && npm run build` thành công.
