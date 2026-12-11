---
phase: 5
title: "Phase 5: Frontend — Community Sidebar User Search & Profile Management"
status: todo
priority: P1
effort: "5h"
dependencies: [1, 2, 3]
---

# Phase 5: Frontend — Community Sidebar User Search & Profile Management

## Goal

Tích hợp tìm kiếm người dùng ngay trong khối **Kết nối cộng đồng** (`CommunitySidebar.tsx`), hoàn thiện trang Hồ sơ cá nhân (`ProfilePage.tsx`) với thống kê đầy đủ & tab lọc trạng thái tin đăng, và nâng cấp `EditProfilePage.tsx` cho phép đổi trường học và tải ảnh đại diện qua pipeline Media hiện có.

## Files to Create / Modify

- Modify: `frontend/src/types/account.types.ts` (bổ sung `UserSearchItem`, cập nhật `MyProfile` có `schoolId`, `totalListings`, `soldListings`, `hiddenListings`, cập nhật `UpdateProfilePayload` có `schoolId`, `avatarMediaAssetId`)
- Modify: `frontend/src/api/accountApi.ts` (bổ sung `searchUsers(q, schoolId, page, size)` và tham số `status` cho `getSellerListings`)
- Modify: `frontend/src/components/layout/CommunitySidebar.tsx` (thêm ô tìm kiếm người dùng + lọc trường gọn, hiển thị kết quả kèm link profile & nút nhắn tin nhanh, gắn link `/users/:id` cho Đồng môn)
- Modify: `frontend/src/pages/ProfilePage.tsx` (hiển thị khối thống kê cho cả chính chủ, thêm tab `Đang bán / Đã bán / Đã ẩn`, sửa hiển thị danh sách tin từ `items`/`totalItems`)
- Modify: `frontend/src/pages/EditProfilePage.tsx` (tích hợp upload avatar qua `mediaUploadApi` / `MediaUploadManager`, chọn trường học từ `schoolApi`, đồng bộ `authStore`)

## Architecture & Data Flow

### 1. Tìm kiếm người dùng trong `CommunitySidebar.tsx`
- Đặt ngay dưới tiêu đề `KẾT NỐI CỘNG ĐỒNG`:
  - Ô input tìm kiếm gọn (`Tìm sinh viên theo tên...`) kèm nút xóa `X` và bộ lọc trường nhỏ (`Tất cả trường` / chọn trường từ `schoolApi.getAllSchools()`).
  - Debounce `300ms` trước khi gọi `useQuery(['user-search', debouncedQ, selectedSchoolId], () => accountApi.searchUsers(...))`.
- **Trạng thái hiển thị:**
  - Khi ô tìm kiếm **có từ khóa hoặc đang chọn trường**: hiển thị danh sách kết quả tìm kiếm (avatar, tên + `VerifiedBadge`, tên trường, click vào dòng dẫn tới `/users/${u.id}`, kèm nút icon `MessageCircle` mở chat 1-1 ngay). Có trạng thái loading skeleton & empty state `"Không tìm thấy sinh viên phù hợp"`.
  - Khi ô tìm kiếm **rỗng và không lọc trường**: hiển thị danh sách **ĐỒNG MÔN** như cũ nhưng bọc mỗi dòng bằng `<Link to={/users/${student.id}}>` (sửa lỗi hiện tại không click được vào hồ sơ đồng môn).

### 2. Hồ sơ cá nhân (`ProfilePage.tsx`)
- **Thống kê:** Hiển thị cho cả `isOwnProfile` lẫn khách:
  - Khách: 2 thẻ (`Đang bán`, `Đã bán`).
  - Chính chủ: 3 thẻ (`Đang bán`, `Đã bán`, `Đã ẩn`).
- **Tab lọc tin đăng:**
  - State `activeStatus: 'ACTIVE' | 'SOLD' | 'HIDDEN'` (mặc định `'ACTIVE'`, đổi tab thì reset `listingPage = 0`).
  - Chính chủ thấy 3 tab: **Đang bán**, **Đã bán**, **Đã ẩn**.
  - Khách thấy 2 tab: **Đang bán**, **Đã bán**.
  - Gọi `accountApi.getSellerListings(userId!, listingPage, 9, activeStatus)` đọc từ `items`, `totalItems`, `totalPages`.

### 3. Chỉnh sửa hồ sơ (`EditProfilePage.tsx`)
- **Upload Avatar qua Pipeline Media hiện có:**
  - Chọn ảnh từ máy (`accept="image/jpeg,image/png,image/webp"`, giới hạn dung lượng theo policy).
  - Tạo phiên upload (`mediaUploadApi.createListingSession()`) → chạy `DirectUploadClient` / `mediaUploadApi` (init → upload MinIO → confirm → poll status tới `READY` để lấy `mediaAssetId` & preview URL).
  - Hiển thị trạng thái rõ ràng ngay dưới avatar: `Đang tải lên...` → `Đang quét bảo mật...` → `Sẵn sàng lưu` (hoặc báo lỗi nếu file bị từ chối/virus).
  - Nếu người dùng bấm **Hủy** hoặc rời trang trước khi lưu, gọi `mediaUploadApi.cancelSession(sessionId)` để không để phiên rác.
- **Chọn trường học (`schoolId`):**
  - Load danh sách trường qua `schoolApi.getAllSchools()` (React Query cache 10 phút), select pre-filled theo `profile.schoolId`.
- **Lưu thay đổi:**
  - Gửi `PATCH /api/v1/users/me` với `{ fullName, schoolId, avatarMediaAssetId }`.
  - Cập nhật cache `['my-profile']`, invalidate `['profile', userId]`, và cập nhật `useAuthStore` để avatar & tên trên `Header` đổi ngay lập tức.

## Implementation Steps

1. Cập nhật `account.types.ts` và `accountApi.ts` (`searchUsers`, `getSellerListings` hỗ trợ `status` & `PageResponse.items`).
2. Nâng cấp `CommunitySidebar.tsx` với ô tìm kiếm sinh viên (debounce 300ms, lọc trường, nút nhắn tin nhanh, link profile) và gắn link `/users/:id` cho Đồng môn.
3. Nâng cấp `ProfilePage.tsx`: khối thống kê 2/3 cột và tab lọc trạng thái bài đăng.
4. Nâng cấp `EditProfilePage.tsx`: luồng upload avatar qua pipeline Media hiện có (có cleanup session khi hủy) + dropdown chọn trường học.

## Risk Assessment & Mitigations

| Rủi ro | Mức độ | Cách khắc phục |
|---|---|---|
| **User bấm "Lưu thay đổi" khi ảnh avatar vẫn đang `PROCESSING` (chưa `READY`)** | Cao | Disable nút "Lưu thay đổi" trong lúc trạng thái upload là `UPLOADING` hoặc `PROCESSING`, hiển thị spinner `"Đang xử lý ảnh đại diện..."`. |
| **Mở nhiều UploadSession rồi rời trang làm cạn quota session của user** | Trung bình | Lưu `sessionId` vào `useRef`, cleanup gọi `mediaUploadApi.cancelSession(sessionId)` khi unmount hoặc bấm Hủy nếu chưa submit thành công. |
| **Gõ nhanh trong `CommunitySidebar` bắn quá nhiều request tìm kiếm** | Thấp | Debounce `300ms`, truyền `signal` của React Query để hủy request cũ, chỉ query khi `q.trim().length >= 1` hoặc `schoolId` được chọn. |
| **Avatar mới lưu xong nhưng `Header` vẫn hiện avatar cũ do `authStore` chưa cập nhật** | Thấp | Trong `onSuccess` của `updateMyProfile`, cập nhật cả `useAuthStore` (`fullName`, `avatarUrl`, `schoolId`) lẫn React Query cache `['my-profile']`. |

## Todo

- [ ] Cập nhật `account.types.ts` và `accountApi.ts`
- [ ] Tích hợp tìm kiếm người dùng & gắn link Đồng môn trong `CommunitySidebar.tsx`
- [ ] Thêm thống kê chính chủ & tab trạng thái tin đăng trong `ProfilePage.tsx`
- [ ] Tích hợp upload avatar (media pipeline) & chọn trường trong `EditProfilePage.tsx`

## Success Criteria & Verification

- `cd frontend && npm run lint && npm run build` pass.
- Gõ tên không dấu trong **Kết nối cộng đồng** hiện đúng người dùng, click mở được Profile và nút nhắn tin mở đúng hộp thoại chat.
- Trang Profile của chính chủ thấy đủ 3 tab `Đang bán / Đã bán / Đã ẩn` và danh sách bài thật; đổi avatar + tên + trường trong `EditProfilePage` xong thấy cập nhật ngay trên Header & Profile.
