---
phase: 4
title: "Phase 4: Forms, Upload Copy Sanitization, Profile & Login Redesign"
status: todo
priority: P1
effort: 5h
dependencies: [1, 2]
---

# Phase 4: Forms, Upload Copy Sanitization, Profile & Login Redesign

## Overview

Migrate listing modals to Radix `Dialog`, redesign `ProfilePage`, `EditProfilePage`, and `LoginPage` to production polish, and enforce the Zero System-Leak copy policy across all upload, form, and authentication surfaces.

## Files to Create / Modify

- Modify: `frontend/src/components/media/MediaDropzoneUploader.tsx`
- Modify: `frontend/src/components/media/CircularUploadProgress.tsx`
- Modify: `frontend/src/components/feed/CreateListingModal.tsx`
- Modify: `frontend/src/components/listing/EditListingModal.tsx`
- Modify: `frontend/src/pages/ProfilePage.tsx`
- Modify: `frontend/src/pages/EditProfilePage.tsx`
- Modify: `frontend/src/pages/LoginPage.tsx`

## Requirements

- [x] **Zero System-Leak Upload Copy (`MediaDropzoneUploader.tsx`, `CircularUploadProgress.tsx`, `EditProfilePage.tsx`, `CreateListingModal.tsx`):**
  - Collapse `PREPARING`, `UPLOADING`, `CONFIRMING`, `PROCESSING` labels into neutral **`Đang tải...`** (with smooth visual progress ring/bar; never mention `máy chủ`, `xác nhận tệp`, `kiểm dịch`, `tối ưu hóa`, or `kiểm tra tệp/ảnh`).
  - `READY`: clean green check icon (no redundant status text).
  - `REJECTED` / `FAILED`: neutral **`Không thể tải tệp này`** + `Thử lại` button.
  - Dropzone helper copy: concise **`Chọn hoặc kéo thả ảnh, video, tài liệu`** (drop verbose `MiB` breakdown line).
  - Pending-upload submit guard in `CreateListingModal.tsx`: **`Vui lòng đợi tải tệp hoàn tất trước khi đăng tin.`**
- [x] **Modals (`CreateListingModal.tsx`, `EditListingModal.tsx`):**
  - Wrap in Radix `Dialog` for proper focus trap, ESC close, and body scroll lock.
  - Title Case headers & labels (`Đăng tin mới`, `Chỉnh sửa tin`, `Danh mục`, `Tiêu đề`, `Giá bán`, `Mô tả`); mobile-safe `text-base sm:text-sm` inputs.
  - Sanitize raw server error strings so internal codes (e.g. `BR-08`) are mapped to clean user-friendly messages.
- [x] **Profile (`ProfilePage.tsx`, `EditProfilePage.tsx`):**
  - Align container widths and card rhythm; migrate `ProfilePage` status filter to Radix `Tabs`.
  - Fix avatar upload progress display in `EditProfilePage.tsx` (`Đang tải ảnh...` with percentage `Math.round((progress ?? 0) * 100)%` or clean spinner; remove `Đang kiểm tra ảnh...`).
- [x] **Login (`LoginPage.tsx`):**
  - Remove non-functional email/password form, floating emoji badges (`📚`, `⚡`), and heavy cursor-tracking 3D tilt/blob animations.
  - Build a crisp, trustworthy student marketplace sign-in screen with Lucide icons, concise value propositions, single primary Google OAuth CTA (`Tiếp tục với Google`), and neutral error message (`Không thể đăng nhập lúc này. Vui lòng thử lại.`).

## Implementation Steps

1. Sanitize `MediaDropzoneUploader.tsx` and `CircularUploadProgress.tsx` stage labels, dropzone text, and touch-friendly item controls.
2. Refactor `CreateListingModal.tsx` and `EditListingModal.tsx` onto Radix `Dialog` with Title Case labels, responsive grids (`grid-cols-1 sm:grid-cols-2`), and clean error handling.
3. Refactor `ProfilePage.tsx` (Radix `Tabs`, aligned header/stats/grid) and `EditProfilePage.tsx` (clean form spacing and neutral avatar upload status).
4. Redesign `LoginPage.tsx` into a clean, focused, emoji-free, production Google OAuth landing card.

## Todo

- [x] Sanitize `MediaDropzoneUploader.tsx` & `CircularUploadProgress.tsx` copy and layout
- [x] Migrate `CreateListingModal.tsx` & `EditListingModal.tsx` to Radix `Dialog` with clean labels/errors
- [x] Refactor `ProfilePage.tsx` (Radix `Tabs`) & `EditProfilePage.tsx` (clean avatar upload copy)
- [x] Redesign `LoginPage.tsx` (remove fake form, emojis, and backend jargon)

## Verification

- `cd frontend && npm run lint && npm run build`
- Grep `MediaDropzoneUploader.tsx`, `CreateListingModal.tsx`, `EditProfilePage.tsx`, `LoginPage.tsx` for banned terms (`máy chủ`, `backend`, `kiểm dịch`, `tối ưu hóa`, `xác nhận tệp`, `kiểm tra`).

## Success Criteria

- Zero internal upload/backend/security steps exposed in UI copy; all modals accessible via Radix `Dialog`; Login and Profile pages clean and responsive.
