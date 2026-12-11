---
phase: 4
title: "Phase 4: Frontend — 3-Level Lazy Comments UI, Home Quick Comment & Listing Detail Upgrade"
status: todo
priority: P1
effort: "6h"
dependencies: [1, 2]
---

# Phase 4: Frontend — 3-Level Lazy Comments UI, Home Quick Comment & Listing Detail Upgrade

## Goal

Xây dựng giao diện bình luận 3 cấp (`depth 0 → 1 → 2`) lazy-load từng tầng giống Facebook trên trang chi tiết bài đăng; tối ưu `ListingCard` ngoài trang Home (chỉ hiện số lượng bình luận + giữ ô viết bình luận nhanh chỉ hiển thị duy nhất comment chính chủ vừa nhập); đồng thời nâng cấp `ListingDetailPage` với Chỉnh sửa tin, Đánh dấu đã bán, Lightbox ảnh và Tin khác của người bán.

## Files to Create / Modify

- Modify: `frontend/src/types/listing.types.ts` (cập nhật `CommentItem` với `depth`, `replyToCommentId`, `replyToAuthor`, `replyCount`, `isDeleted`, `updatedAt`)
- Modify: `frontend/src/api/listingApi.ts` (bổ sung `getCommentReplies`, `updateComment`, `deleteComment`, `updateListing`, `markAsSold`)
- Create: `frontend/src/components/listing/CommentSection.tsx` (component bình luận 3 cấp lazy-load từng tầng)
- Create: `frontend/src/components/listing/CommentNode.tsx` (component đệ quy tối đa 3 tầng render node + nhánh con lazy-load + inline reply/edit/delete)
- Create: `frontend/src/components/listing/EditListingModal.tsx` (modal chỉnh sửa tin đăng có optimistic locking `version`)
- Create: `frontend/src/components/listing/MediaLightbox.tsx` (lightbox phóng to ảnh, điều hướng trái/phải, phím `Esc`)
- Modify: `frontend/src/pages/ListingDetailPage.tsx` (tích hợp `CommentSection` với anchor `#comments`, `EditListingModal`, nút Đánh dấu đã bán, `MediaLightbox`, chỉ báo `1/N`, banner tin Cần mua, mục Tin khác của người bán)
- Modify: `frontend/src/components/feed/ListingCard.tsx` (gỡ mở rộng danh sách comment người khác; hiển thị `commentCount` link sang `/listings/:id#comments`; giữ form nhập nhanh tại chỗ và chỉ render các comment người dùng vừa tự nhập)

## Architecture & Data Flow

### 1. Cây Bình luận 3 cấp Lazy-load từng tầng (`CommentSection.tsx` + `CommentNode.tsx`)
- **Tầng 0 (Root):** `CommentSection` dùng `useInfiniteQuery(['listing-comments', listingId])` gọi `listingApi.getComments(listingId, page, 15)`. Nút **"Xem thêm bình luận"** khi `hasNext === true`.
- **Mở rộng từng tầng (`CommentNode`):**
  - Mỗi node hiển thị: avatar, tên tác giả (`UserHoverCard` + badge `Người bán` nếu `author.id === sellerId`), thời gian tương đối, nhãn `(đã chỉnh sửa)` nếu `updatedAt > createdAt`.
  - Nếu `comment.isDeleted === true`: hiển thị khung mờ nghiêng *"Bình luận này đã bị xóa"* (ẩn nút Trả lời/Sửa/Xóa), nhưng **vẫn giữ nguyên nút/nhánh replies bên dưới**.
  - Nếu `comment.replyToAuthor` tồn tại (tầng 1 & tầng 2): hiển thị tag màu xanh **@{replyToAuthor.fullName}** ngay đầu nội dung (y hệt Facebook).
  - Nếu `comment.replyCount > 0` và chưa mở: hiển thị nút nhánh `↳ Xem {replyCount} câu trả lời`. Khi bấm → gọi `useInfiniteQuery(['comment-replies', listingId, comment.id])` qua `GET /listings/{listingId}/comments/{comment.id}/replies?page=0&size=10`. Nếu `hasNext === true`, hiện nút `"Xem thêm câu trả lời"` ở cuối nhánh đó.
  - **Đường nối nhánh trực quan:** Tầng 1 thụt `ml-8 pl-3 border-l-2 border-slate-200`, tầng 2 thụt thêm `ml-7 pl-3 border-l-2 border-slate-200` (tối đa 3 tầng — không bao giờ thụt sâu thêm gây vỡ mobile).
  - **Hành động Trả lời / Sửa / Xóa:**
    - Bấm **Trả lời** trên node tầng 0 hoặc tầng 1 → mở ô nhập ngay dưới nhánh con của node đó; gửi thành công sẽ tự mở nhánh và chèn reply mới vào danh sách con.
    - Bấm **Trả lời** trên node tầng 2 → mở ô nhập ở cuối nhánh tầng 2 hiện tại với banner `Trả lời @Tên [Hủy]`; gửi thành công sẽ chèn vào cùng nhánh tầng 2 (`parentId = node.parentId`).
    - Nếu bài đăng đang `HIDDEN` / `DELETED`, ẩn form nhập bình luận.

### 2. Trang Home (`ListingCard.tsx`)
- **Không tải comment người khác:** Xóa hoàn toàn hàm `toggleComments`, state `showComments`, `isLoadingComments`, và call `listingApi.getComments` khỏi `ListingCard.tsx`.
- **Hiển thị số lượng bình luận:** Nút/link ở footer hiển thị `{localCommentCount} bình luận` (hoặc `Chưa có bình luận`), bấm vào điều hướng thẳng tới `/listings/${post.id}#comments`.
- **Bình luận nhanh tại chỗ:** Giữ nguyên form nhập ngắn trên `ListingCard`. Khi người dùng submit thành công (`listingApi.createComment(post.id, text)`):
  - Tăng `localCommentCount + 1`.
  - Thêm vào state `mySubmittedComments` và **chỉ hiển thị duy nhất các bình luận do chính người dùng vừa nhập** ngay dưới ô input (kèm link nhỏ `"Xem tất cả bình luận →"` dẫn tới `/listings/${post.id}#comments`).

### 3. Nâng cấp `ListingDetailPage.tsx`
- **Quản lý bài đăng cho chủ bài (`isOwnPost`):** Chỉnh sửa (`EditListingModal`), Đánh dấu đã bán (`status === 'ACTIVE'`), Ẩn tin / Hiện lại tin, Xóa vĩnh viễn. Banner vàng rõ khi chủ bài đang xem bài `HIDDEN`.
- **EditListingModal:** Nạp sẵn dữ liệu hiện có, truyền `version: post.version`, xử lý lỗi xung đột BR-08 với nút "Tải lại tin đăng".
- **Media Gallery & Lightbox:** Badge `1 / N`, click ảnh mở `MediaLightbox` (`ArrowLeft`/`ArrowRight`/`Escape`).
- **Tin khác của người bán:** Gọi `accountApi.getSellerListings(post.seller.id, 0, 5, 'ACTIVE')`, lọc bỏ `post.id`, hiển thị tối đa 4 thẻ ở cuối trang.

## Implementation Steps

1. Cập nhật `frontend/src/types/listing.types.ts` và bổ sung `getCommentReplies`, `updateComment`, `deleteComment`, `updateListing`, `markAsSold` vào `frontend/src/api/listingApi.ts`.
2. Xây dựng `CommentNode.tsx` và `CommentSection.tsx` (3 tầng lazy-load từng tầng, placeholder đã xóa, inline reply/edit/delete).
3. Cập nhật `ListingCard.tsx`: gỡ `getComments` / expand comment người khác, giữ form comment nhanh chỉ hiển thị comment chính chủ vừa nhập + link `commentCount` sang `/listings/:id#comments`.
4. Xây dựng `MediaLightbox.tsx` và `EditListingModal.tsx`, tích hợp vào `ListingDetailPage.tsx` (hỗ trợ auto-scroll tới `#comments` khi có hash).

## Risk Assessment & Mitigations

| Rủi ro | Mức độ | Cách khắc phục |
|---|---|---|
| **Reply vào node tầng 2 nhưng cache React Query đang khóa theo `parentId` của tầng 1 nên UI không hiện reply mới** | Cao | Khi `target.depth === 2`, target cache key để append/invalidate là `['comment-replies', listingId, target.parentId]` (chính là nhánh tầng 2 hiện tại), còn với `depth < 2` là `['comment-replies', listingId, target.id]`. |
| **Xung đột `version` (BR-08) khi chủ bài vừa Ẩn/Sửa ở tab khác** | Trung bình | Luôn gửi `post.version` mới nhất; bắt lỗi BR-08 hiển thị nút gọi `invalidateQueries(['listing-detail', id])`. |
| **Chỉnh sửa tin làm mất `mediaAssetIds` cũ nếu user không sửa ảnh** | Cao | Trong `EditListingModal`, chỉ gửi `mediaAssetIds` khi user thay đổi danh sách media hoặc giữ nguyên mảng ID hiện có theo đúng thứ tự. |
| **Người dùng chưa đăng nhập bấm gửi comment nhanh trên Home** | Thấp | Kiểm tra `isAuthenticated` trước khi submit; nếu chưa đăng nhập điều hướng sang `/login`. |

## Todo

- [ ] Cập nhật `listing.types.ts` và `listingApi.ts`
- [ ] Tạo `CommentNode.tsx` và `CommentSection.tsx` (3 tầng lazy-load từng tầng kiểu Facebook)
- [ ] Tinh gọn `ListingCard.tsx` (chỉ hiện `commentCount` + form nhanh chỉ hiện comment chính chủ vừa nhập)
- [ ] Tạo `MediaLightbox.tsx`, `EditListingModal.tsx` và tích hợp vào `ListingDetailPage.tsx`

## Success Criteria & Verification

- `cd frontend && npm run lint && npm run build` pass.
- Ngoài Home: không gọi `GET /comments`; gửi comment nhanh trên card chỉ hiện duy nhất comment mình vừa nhập + tăng số đếm; bấm vào số bình luận mở `/listings/:id#comments`.
- Trong Detail: mở trang chỉ load tầng 0 + `replyCount`; bấm `"Xem N câu trả lời"` ở tầng 0 mở tầng 1 + `replyCount` của tầng 1; bấm ở tầng 1 mở tầng 2; reply ở tầng 2 giữ nguyên tầng 2 kèm `@Tên`.
- Chủ bài thử: Ẩn tin → không bị 404 → Hiện lại tin → Sửa tin → Đánh dấu đã bán đều hoạt động trơn tru.
