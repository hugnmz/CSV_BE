---
phase: 2
title: "Phase 2: Nâng giới hạn 15 Media/bài đăng (BE + FE) & Gỡ chặn Chat Upload"
status: pending
priority: P1
effort: "1h"
dependencies: [1]
---

# Phase 2: Nâng giới hạn 15 Media/bài đăng (BE + FE) & Gỡ chặn Chat Upload

## Goal
Đồng bộ nâng giới hạn số lượng media cho mỗi bài đăng từ `5` lên `15` ở toàn bộ tầng DTO, Repository, Service (Backend) và Constant, Uploader UI (Frontend), đồng thời bỏ giới hạn 2 file upload đồng thời trong `ChatFileService`.

## Files to Create / Modify
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/dto/request/CreateMarketPostRequest.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/dto/request/UpdateMarketPostRequest.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/listing/service/impl/ListingServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/MediaListingBindingServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/repository/MediaAssetRepository.java`
- Modify: `frontend/src/types/media.types.ts`
- Modify: `frontend/src/components/media/MediaDropzoneUploader.tsx`
- Modify: `frontend/src/service/media/MediaUploadManager.ts`
- Modify: `frontend/src/service/chat/ChatFileService.ts`

## Requirements
- [x] Backend cho phép tối đa `15` media trên `CreateMarketPostRequest`, `UpdateMarketPostRequest`, `ListingServiceImpl`, `MediaListingBindingServiceImpl`, và `MediaAssetRepository` (từ chối nếu > `15`).
- [x] Frontend đặt `MAX_LISTING_MEDIA_COUNT = 15` trong `media.types.ts`; `MediaDropzoneUploader.tsx` hiển thị động `Đã đạt tối đa ${maxCount} tệp cho bài đăng` thay vì hardcode `5`.
- [x] `ChatFileService.ts` bỏ giới hạn `this.uploads.size >= 2` để cho phép tải lên nhiều file chat song song.

## Implementation Steps
1. **Backend — nâng từ `5` → `15`:**
   - `CreateMarketPostRequest.java` & `UpdateMarketPostRequest.java`: đổi `@Size(max = 5, ...)` → `@Size(max = 15, message = "Tối đa 15 tệp media cho mỗi tin đăng")`.
   - `ListingServiceImpl.java`: đổi `request.getMediaAssetIds().size() > 5` → `> 15`.
   - `MediaListingBindingServiceImpl.java`: đổi `requested.size() > 5` → `> 15`.
   - `MediaAssetRepository.java`: đổi `@Size(max = 5, ...)` → `@Size(max = 15, message = "Tối đa 15 tệp media cho mỗi tin đăng")`.
2. **Frontend — nâng từ `5` → `15` & gỡ chặn chat:**
   - `frontend/src/types/media.types.ts`: đổi `MAX_LISTING_MEDIA_COUNT = 15`.
   - `frontend/src/components/media/MediaDropzoneUploader.tsx`: đổi chuỗi `'Đã đạt tối đa 5 tệp cho bài đăng'` sang `` `Đã đạt tối đa ${maxCount} tệp cho bài đăng` ``.
   - `frontend/src/service/media/MediaUploadManager.ts`: cập nhật comment doc cho khớp `15` tệp.
   - `frontend/src/service/chat/ChatFileService.ts`: bỏ điều kiện `|| this.uploads.size >= 2` ở dòng 35.

## Todo
- [x] Nâng giới hạn media bài đăng từ 5 → 15 tại 5 file Backend
- [x] Nâng `MAX_LISTING_MEDIA_COUNT = 15` và sửa text hardcode `5` ở `MediaDropzoneUploader.tsx`
- [x] Gỡ giới hạn `this.uploads.size >= 2` trong `ChatFileService.ts`

## Verification
- `cd backend && ./mvnw test -B && ./mvnw compile -B`
- `cd frontend && npm run lint && npm run build`

## Success Criteria
- Không còn chỗ nào hardcode giới hạn `5` media cho bài đăng ở cả Backend lẫn Frontend.
- Backend test/compile và Frontend lint/build đều xanh.
