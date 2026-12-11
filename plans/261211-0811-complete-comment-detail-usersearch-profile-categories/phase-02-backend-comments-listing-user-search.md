---
phase: 2
title: "Phase 2: Backend — 3-Level Lazy Comments, Listing Detail Owner Access & User Search"
status: todo
priority: P1
effort: "6h"
dependencies: [1]
---

# Phase 2: Backend — 3-Level Lazy Comments, Listing Detail Owner Access & User Search

## Goal

Hoàn thiện toàn bộ API Backend cho 3 nhóm nghiệp vụ: bình luận tối đa 3 cấp (`depth 0 → 1 → 2`) lazy-load từng tầng kiểu Facebook kèm sửa/xóa (giữ placeholder khi còn con), cho phép chính chủ xem bài đăng đang ẩn & lọc tin theo trạng thái + batch-load `commentCount` chuẩn trên Home feed, và API tìm kiếm người dùng không dấu bằng PostgreSQL `unaccent` + `pg_trgm`.

## Files to Create / Modify

- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/entity/Comment.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/dto/response/CommentResponse.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/listing/dto/request/UpdateCommentRequest.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/repository/CommentRepository.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/mapper/ListingMapper.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/controller/CommentController.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/controller/ListingsController.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/service/ListingService.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/service/impl/ListingServiceImpl.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/account/dto/response/UserSearchItemResponse.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/auth/repository/UserRepository.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/account/controller/AccountController.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/account/service/AccountService.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/account/service/impl/AccountServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/common/security/SecurityConfig.java`

## Architecture & Data Flow

### 1. Bình luận tối đa 3 cấp (`depth = 0, 1, 2`) + Lazy-load từng tầng
- **Entity `Comment`:** bổ sung `depth` (`short`, default `0`), `replyToComment` (`reply_to_comment_id`), và `replyToAuthor` (`reply_to_author_id`).
- **DTO `CommentResponse`:** trả `id`, `marketPostId`, `author`, `content` (nếu `isDeleted == true` thì trả `null` hoặc rỗng để không lộ nội dung đã xóa), `parentId`, `depth`, `replyToCommentId`, `replyToAuthor`, `replyCount` (số con trực tiếp còn hiển thị được), `isDeleted`, `createdAt`, `updatedAt`.
- **Tạo bình luận (`POST /api/v1/listings/{listingId}/comments`):**
  - Chặn nếu `post.status` là `HIDDEN` hoặc `DELETED` (`400 BadRequestException`).
  - Nếu `request.parentId == null`: tạo node tầng 0 (`parent = null`, `depth = 0`).
  - Nếu `request.parentId != null`:
    - Kiểm tra `target` tồn tại, `isDeleted == false`, và thuộc đúng `listingId`.
    - Quy tắc 3 tầng (giống Facebook):
      - Nếu `target.depth < 2` (tầng 0 hoặc tầng 1): `comment.parent = target`, `comment.depth = target.depth + 1`.
      - Nếu `target.depth >= 2` (tầng 2): giữ ở tầng 2 → `comment.parent = target.parent`, `comment.depth = 2`.
    - Luôn gán `comment.replyToComment = target` và `comment.replyToAuthor = target.author` để hiển thị `@Tên` chính xác.
- **Đọc bình luận gốc (`GET /api/v1/listings/{listingId}/comments?page=0&size=15`):**
  - Chỉ trả các node **tầng 0 (`parent IS NULL`)** thỏa mãn: `isDeleted = false` **HOẶC** (`isDeleted = true` nhưng vẫn còn ít nhất 1 con hiển thị được).
  - Query 1: phân trang root comments (`ORDER BY createdAt DESC`), `JOIN FETCH c.author`.
  - Query 2: 1 query `GROUP BY c.parent.id` đếm số con trực tiếp (`replyCount`) cho danh sách `rootIds` (đếm các con chưa xóa hoặc các con đã xóa nhưng còn cháu chưa xóa).
- **Đọc phản hồi theo từng tầng (`GET /api/v1/listings/{listingId}/comments/{parentId}/replies?page=0&size=10`):**
  - Kiểm tra `parentId` thuộc đúng `listingId`.
  - Query 1: phân trang con trực tiếp (`WHERE c.parent.id = :parentId` và thỏa điều kiện hiển thị, `ORDER BY createdAt ASC`), `JOIN FETCH c.author LEFT JOIN FETCH c.replyToAuthor`.
  - Query 2: 1 query `GROUP BY c.parent.id` đếm `replyCount` cho các con vừa lấy (với node tầng 2 thì `replyCount = 0`, có thể bỏ qua query 2 khi `parent.depth >= 1`).
- **Sửa & Xóa bình luận:**
  - `PATCH /api/v1/listings/{listingId}/comments/{commentId}`: chỉ tác giả (`author.id == currentUser.id`) và chưa bị xóa; sanitize content bằng `HtmlSanitizerUtil.sanitize`.
  - `DELETE /api/v1/listings/{listingId}/comments/{commentId}`: cho phép `author`, chủ bài đăng (`post.seller.id`), hoặc `ROLE_ADMIN`; set `isDeleted = true`. Trả về thông tin có còn con không (`hasReplies`) để FE quyết định ẩn hẳn (nếu không còn con) hay chuyển thành placeholder mờ *"Bình luận này đã bị xóa"* (nếu còn con).

### 2. Chi tiết bài đăng, Home Feed `commentCount` & Lọc tin theo người bán
- `searchAndFilterListings` (Home feed): sau khi map `MarketPostDocument` từ ES, chạy **1 query batch** `commentRepository.countByMarketPostIdsAndIsDeletedFalse(postIds)` để gắn `commentCount` chính xác từ PostgreSQL (khắc phục lỗi `commentCount` bị 0 trên Home).
- `getListingDetail`:
  - `DELETED` → luôn ném `NotFoundException`.
  - `HIDDEN` → chỉ cho phép nếu `currUser != null && (post.seller.id == currUser.id || isAdmin)`; chính chủ xem bài `HIDDEN` không tăng `viewCount`.
- `GET /api/v1/listings/users/{sellerId}?status=ACTIVE&page=0&size=12`:
  - `status` nhận `ACTIVE` (mặc định), `SOLD`, `HIDDEN`.
  - `HIDDEN` chỉ cho phép khi `currentUser != null && currentUser.id == sellerId` (ngược lại trả `403 Forbidden`).

### 3. Tìm kiếm người dùng (`GET /api/v1/users/search`)
- `UserRepository`: native query phân trang (`countQuery` riêng):
  - `WHERE u.status = 'ACTIVE'`
  - Lọc `q` bằng `immutable_unaccent(lower(u.full_name)) LIKE '%' || immutable_unaccent(lower(:q)) || '%'` (đã escape `%` và `_`).
  - Lọc tùy chọn `schoolId`, tùy chọn loại trừ `currentUser.id`.
  - Sắp xếp theo `similarity(...) DESC, u.reputation_score DESC, u.created_at DESC`.
- `UserSearchItemResponse`: chỉ gồm `id`, `fullName`, `avatarUrl`, `schoolId`, `schoolName`, `verifiedStudent`, `reputationScore` (**tuyệt đối không có `email`**).
- `SecurityConfig`: đặt `.requestMatchers("/api/v1/users/search").authenticated()` **trước** rule `permitAll()` của `/api/v1/users/*`.

## Implementation Steps

1. Cập nhật `Comment.java` (`depth`, `replyToComment`, `replyToAuthor`), `CommentResponse.java`, tạo `UpdateCommentRequest.java`, cập nhật `ListingMapper.java`.
2. Bổ sung query phân trang tầng 0, query phân trang con theo `parentId`, và query đếm `replyCount` theo batch `parentIds` trong `CommentRepository.java`.
3. Triển khai `createComment` (quy tắc 3 tầng), `getComments` (tầng 0 + `replyCount`), `getCommentReplies` (lazy từng tầng + `replyCount`), `updateComment`, `deleteComment` trong `ListingService` / `ListingServiceImpl` và expose ở `CommentController`.
4. Bổ sung batch-load `commentCount` trong `searchAndFilterListings`, cập nhật `getListingDetail` (chủ bài xem `HIDDEN`) và `getSellerListings` (nhận `status` + `@AuthenticationPrincipal`).
5. Tạo `UserSearchItemResponse.java`, viết query tìm kiếm `unaccent+pg_trgm` ở `UserRepository`, triển khai `searchUsers` trong `AccountServiceImpl`, expose `GET /api/v1/users/search` và siết `SecurityConfig.java`.

## Risk Assessment & Mitigations

| Rủi ro | Mức độ | Cách khắc phục |
|---|---|---|
| **Path `/api/v1/users/search` bị khớp nhầm với `permitAll()` của `/api/v1/users/*`** | Cao | Bắt buộc đặt `.requestMatchers("/api/v1/users/search").authenticated()` **trước** `.permitAll()` của `/api/v1/users/*` trong `SecurityConfig.java`. |
| **Lộ nội dung bình luận đã xóa khi giữ node cha làm placeholder** | Cao | Khi `comment.isDeleted == true`, mapper/service **bắt buộc** trả `content = null` (không trả nội dung gốc xuống JSON). |
| **Node cha đã xóa mà tất cả con về sau cũng bị xóa → còn lại placeholder "ma" không có con** | Trung bình | Query root & replies chỉ chọn node thỏa `isDeleted = false OR EXISTS (con chưa xóa / con có cháu chưa xóa)` — tự động ẩn node đã xóa ngay khi không còn con nào sống. |
| **Lộ tin `HIDDEN` của người khác qua `GET /listings/users/{sellerId}?status=HIDDEN`** | Cao | Kiểm tra rõ `currentUser != null && currentUser.getId().equals(sellerId)` trước khi query `HIDDEN`, nếu không trả `403 Forbidden`. |
| **SQL injection hoặc query quá rộng khi `q` chứa `%` `_`** | Trung bình | Escape `%` và `_` trong từ khóa trước khi ghép `LIKE`, giới hạn `size <= 20`, dùng parameter binding. |

## Todo

- [ ] Cập nhật `Comment` (`depth`, `replyToComment`, `replyToAuthor`), `CommentResponse`, `UpdateCommentRequest`, `ListingMapper`
- [ ] Viết query lazy từng tầng + batch `replyCount` ở `CommentRepository`
- [ ] Triển khai `create/get/getReplies/update/delete` comment 3 cấp ở `ListingServiceImpl` & `CommentController`
- [ ] Batch-load `commentCount` cho `searchAndFilterListings`, mở quyền chủ bài xem `HIDDEN`, thêm filter `status` cho `getSellerListings`
- [ ] Triển khai `GET /api/v1/users/search` (`unaccent+pg_trgm`) và siết `SecurityConfig`

## Success Criteria & Verification

- `cd backend && ./mvnw compile -B` thành công.
- Kiểm thử API:
  - `GET /api/v1/listings/{id}/comments` chỉ trả tầng 0 kèm `replyCount`; gọi `GET /comments/{parentId}/replies` trả đúng con trực tiếp + `replyCount` của tầng đó.
  - Reply vào node `depth = 2` tạo node mới vẫn có `depth = 2`, `parentId = target.parentId`, và `replyToAuthor = target.author`.
  - Xóa node tầng 0 còn con trả `isDeleted = true` và `content = null`; xóa node không có con thì biến mất khỏi danh sách.
  - `GET /api/v1/listings` trả `commentCount` khớp DB; `GET /api/v1/users/search?q=minh quan` trả đúng user không có `email` và yêu cầu JWT (`401` khi không có token).
