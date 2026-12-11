---
phase: 3
title: "Phase 3: Backend — Profile Stats, School Update & Avatar Media Binding"
status: todo
priority: P1
effort: "5h"
dependencies: [1]
---

# Phase 3: Backend — Profile Stats, School Update & Avatar Media Binding

## Goal

Hoàn thiện API hồ sơ cá nhân (`GET /api/v1/users/me`, `PATCH /api/v1/users/me`) với đầy đủ thống kê tin đăng cho chính chủ, hỗ trợ đổi trường học (`schoolId`), và gắn kết Avatar an toàn qua pipeline Media Upload hiện có (được bảo vệ khỏi `UploadSessionReaper` và dọn sạch avatar cũ khi thay mới).

## Files to Create / Modify

- Modify: `backend/src/main/java/com/chosinhvien/backend/media/entity/MediaUpload.java` (thêm field `avatarUserId`)
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/repository/MediaUploadRepository.java` (thêm query `findByAvatarUserId`)
- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/MediaAvatarBindingService.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaAvatarBindingServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/worker/UploadSessionReaper.java` (thêm `upload.getAvatarUserId() != null` vào `isBound`)
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaListingBindingServiceImpl.java` (chặn gắn upload đã bound làm avatar vào listing)
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/repository/MarketPostRepository.java` (thêm `countHiddenListingsBySellerId`)
- Modify: `backend/src/main/java/com/chosinhvien/backend/account/dto/response/MyProfileResponse.java` (thêm `schoolId`, `totalListings`, `soldListings`, `hiddenListings`)
- Modify: `backend/src/main/java/com/chosinhvien/backend/account/dto/request/UpdateProfileRequest.java` (thêm `schoolId`, `avatarMediaAssetId`)
- Modify: `backend/src/main/java/com/chosinhvien/backend/account/service/impl/AccountServiceImpl.java`

## Architecture & Data Flow

### Luồng gắn Avatar tái sử dụng Media Pipeline
1. FE mở session bằng `POST /api/v1/media/upload-sessions` (tái sử dụng `purpose = LISTING` — bucket public, có ClamAV + `ImageRenditionProcessorImpl`).
2. FE upload ảnh (`kind = IMAGE`) → `confirm` → poll `/api/v1/media/{uploadId}/status` cho tới khi `status = READY` và có `mediaAssetId`.
3. FE gửi `PATCH /api/v1/users/me` với `{ fullName, schoolId, avatarMediaAssetId }`.
4. `AccountServiceImpl.updateMyProfile` gọi `MediaAvatarBindingService.bindAvatar(user.getId(), request.avatarMediaAssetId())`:
   - Tìm `MediaUpload` mới theo `mediaAssetId` và danh sách `MediaUpload` cũ đang gắn `avatarUserId = user.getId()`.
   - Khóa theo thứ tự cố định **SESSION → UPLOAD** (giống `MediaListingBindingServiceImpl` để chống deadlock).
   - Kiểm tra điều kiện hợp lệ cho upload mới:
     - `purpose == UploadPurpose.LISTING`
     - `kind == UploadKind.IMAGE`
     - `ownerId.equals(userId)`
     - `status == UploadStatus.READY`
     - `listingId == null` (chưa gắn vào bài đăng nào)
     - `avatarUserId == null || avatarUserId.equals(userId)`
     - Nếu chưa gắn vào chính user này thì `session` chưa `closed` và chưa quá `expiresAt`.
   - Gắn `newUpload.setAvatarUserId(userId)`.
   - Gỡ upload avatar cũ (nếu khác `newUpload.id`): set `oldUpload.setAvatarUserId(null)` và đánh dấu các `MediaObject` của nó `retained = false`, `deleteRequested = true`, `deleteAfter = now` để `MediaObjectCleanupWorker` dọn khỏi MinIO.
   - Trả về `MediaAsset.getUrl()` để `AccountServiceImpl` gán vào `user.setAvatarUrl(...)`.

### Cập nhật School & Thống kê Profile
- `MyProfileResponse` bổ sung `schoolId`, `totalListings` (`ACTIVE`), `soldListings` (`SOLD`), `hiddenListings` (`HIDDEN`).
- `AccountServiceImpl.updateMyProfile`:
  - `user.setFullName(HtmlSanitizerUtil.sanitize(request.fullName().trim()))`.
  - Nếu `request.schoolId() != null`: kiểm tra tồn tại qua `SchoolRepository.findById` → gán `user.setSchool(school)`.
  - Bỏ qua hoàn toàn `request.avatarUrl()` tự nhập để tránh SSRF/URL giả mạo; chỉ cập nhật `avatarUrl` qua `avatarMediaAssetId` đã qua pipeline.

## Implementation Steps

1. Thêm trường `avatarUserId` vào `MediaUpload.java` (map cột `avatar_user_id`) và thêm method `findByAvatarUserId(UUID userId)` vào `MediaUploadRepository.java`.
2. Tạo `MediaAvatarBindingService` & `MediaAvatarBindingServiceImpl` (inject `ObjectProvider<MediaAvatarBindingService>` vào `AccountServiceImpl` giống cách `ListingServiceImpl` làm để vẫn khởi động được khi `app.media.enabled=false`).
3. Cập nhật `UploadSessionReaper.isBound(MediaUpload)` thêm `|| upload.getAvatarUserId() != null`.
4. Cập nhật `MediaListingBindingServiceImpl.replace(...)` thêm check `me.getAvatarUserId() != null` → ném `MediaException.conflict("MEDIA_NOT_READY_OR_ALREADY_BOUND")`.
5. Thêm `countHiddenListingsBySellerId` trong `MarketPostRepository.java`.
6. Cập nhật `MyProfileResponse`, `UpdateProfileRequest`, và `AccountServiceImpl` (`getMyProfile`, `updateMyProfile`).

## Risk Assessment & Mitigations

| Rủi ro | Mức độ | Cách khắc phục |
|---|---|---|
| **`UploadSessionReaper` xóa mất avatar của user sau khi hết hạn session** | Cao | Bắt buộc cập nhật `UploadSessionReaper.isBound()` kiểm tra `avatarUserId != null` trong cùng phase trước khi bật UI upload avatar. |
| **Deadlock giữa concurrent update profile và `UploadSessionReaper`** | Trung bình | Tuân thủ đúng thứ tự khóa `SESSION -> UPLOAD` theo UUID tăng dần giống `MediaListingBindingServiceImpl`. |
| **User gửi `mediaAssetId` là file PDF/Video hoặc ảnh của người khác để làm avatar** | Cao | Kiểm tra cứng `kind == IMAGE`, `ownerId == currentUser.id`, `purpose == LISTING`, `listingId == null`, `status == READY`. |
| **Môi trường dev tắt `MEDIA_UPLOAD_ENABLED=false` gây lỗi startup bean** | Trung bình | Inject `ObjectProvider<MediaAvatarBindingService>` vào `AccountServiceImpl`; nếu null mà client gửi `avatarMediaAssetId` thì trả `BadRequestException("Chức năng tải ảnh đại diện đang tạm tắt")`. |
| **Avatar cũ bị bỏ lại thành rác trên MinIO khi user đổi ảnh nhiều lần** | Thấp | `MediaAvatarBindingServiceImpl` tự động release `MediaUpload` cũ và đặt `deleteRequested = true` cho `MediaObject` cũ. |

## Todo

- [ ] Thêm `avatarUserId` vào `MediaUpload` và query `findByAvatarUserId`
- [ ] Tạo `MediaAvatarBindingService` & `MediaAvatarBindingServiceImpl`
- [ ] Cập nhật `UploadSessionReaper.isBound()` và guard ở `MediaListingBindingServiceImpl`
- [ ] Thêm `countHiddenListingsBySellerId` và cập nhật `MyProfileResponse`, `UpdateProfileRequest`
- [ ] Cập nhật `AccountServiceImpl` hỗ trợ `fullName`, `schoolId`, `avatarMediaAssetId` và thống kê

## Success Criteria & Verification

- `cd backend && ./mvnw compile -B` thành công.
- Test `GET /api/v1/users/me` trả về đầy đủ `schoolId`, `totalListings`, `soldListings`, `hiddenListings`.
- Test `PATCH /api/v1/users/me` với `avatarMediaAssetId` hợp lệ cập nhật được `avatarUrl`, `media_uploads.avatar_user_id` được gán, và `UploadSessionReaper` bỏ qua upload đó.
