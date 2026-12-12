---
phase: 1
title: "Phase 1: Gỡ bỏ toàn bộ Upload Quota per-user ở Backend"
status: pending
priority: P1
effort: "1h"
dependencies: []
---

# Phase 1: Gỡ bỏ toàn bộ Upload Quota per-user ở Backend

## Goal
Xóa bỏ hoàn toàn các bước kiểm tra quota theo ngày (`dailyBytes`, `dailyFiles`), theo phút (`perMinute`) và theo số lượt đồng thời (`activeUploads`) ở cả Media Upload Pipeline và Chat Attachment Backend.

## Files to Create / Modify
- Modify: `backend/src/main/java/com/chosinhvien/backend/media/service/impl/UploadInitStoreImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ChatAttachmentStateService.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/config/ChatAttachmentStartupValidator.java` (nếu còn validate ràng buộc `dailyBytes`/`dailyFiles` không cần thiết)

## Requirements
- [x] `UploadInitStoreImpl.initialize(...)` không còn gọi `enforceQuotas(ownerId, request.fileSize(), now)` và xóa hàm `enforceQuotas(...)` (bỏ hẳn `perMinute`, `activeUploads`, `dailyBytes`).
- [x] `ChatAttachmentStateService` không còn chặn theo `dailyBytes` (100 MiB/ngày) và `dailyFiles` (100 file/ngày).
- [x] Giữ nguyên kiểm tra kích thước & định dạng từng file (`MediaFilePolicy.validate(...)`), kiểm tra session hợp lệ, và `UploadCapacityGuardImpl` (backlog toàn hệ thống).

## Implementation Steps
1. **Cập nhật `UploadInitStoreImpl.java`:**
   - Xóa lời gọi `enforceQuotas(ownerId, request.fileSize(), now);` tại dòng 107 và xóa method `private void enforceQuotas(...)` (dòng 172–188).
   - Dọn import `Duration` nếu không còn dùng.
2. **Cập nhật `ChatAttachmentStateService.java`:**
   - Xóa điều kiện kiểm tra `repository.reservedBytes(account, since)` và `repository.countByOwnerIdAndCreatedAtGreaterThanEqual(account, since)` (dòng 74–75).
3. **Kiểm tra cấu hình & validator liên quan:**
   - Đảm bảo `MediaUploadProperties` / `ChatAttachmentProperties` vẫn tương thích ngược nếu `.env.prod` đang truyền biến `MEDIA_DAILY_BYTES` hoặc `CHAT_ATTACHMENT_DAILY_BYTES` (không làm lỗi startup khi Spring bind properties).

## Todo
- [x] Xóa `enforceQuotas(...)` trong `UploadInitStoreImpl.java`
- [x] Xóa kiểm tra `dailyBytes` & `dailyFiles` trong `ChatAttachmentStateService.java`
- [x] Kiểm tra startup compatibility với biến môi trường hiện có trong `application.yaml` / `.env.prod`

## Verification
- `cd backend && ./mvnw test -B && ./mvnw compile -B`

## Success Criteria
- Không còn bất kỳ nhánh nào ném `UPLOAD_QUOTA_EXCEEDED` khi khởi tạo upload.
- Backend compile & pass toàn bộ unit tests.
