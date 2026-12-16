---
phase: 2
title: "Phase 2: Responsive App Shell, Header, Mobile Search/Drawer & Sidebars"
status: todo
priority: P1
effort: 5h
dependencies: [1]
---

# Phase 2: Responsive App Shell, Header, Mobile Search/Drawer & Sidebars

## Overview

Rebuild the global navigation shell (`MainLayout`, `Header`, `CategorySidebar`, `CommunitySidebar`, `Footer`) so desktop, tablet, and mobile viewports share exact horizontal gutters (`max-w-7xl mx-auto px-4 sm:px-6 lg:px-8`), full feature parity (search, categories, student directory, account/logout), and clean production copy.

## Files to Create / Modify

- Modify: `frontend/src/components/layout/Header.tsx`
- Modify: `frontend/src/components/layout/CategorySidebar.tsx`
- Modify: `frontend/src/components/layout/CommunitySidebar.tsx`
- Modify: `frontend/src/components/layout/Footer.tsx`
- Modify: `frontend/src/components/layout/MainLayout.tsx`

## Requirements

- [x] `Header.tsx`: fixed `h-16` sticky header with Title Case labels (`Trang chủ`, `Đăng tin`, `Tin nhắn`), prominent primary `Đăng tin` CTA, and Radix `DropdownMenu` on user avatar (`Hồ sơ cá nhân`, `Chỉnh sửa hồ sơ`, `Đăng xuất`).
- [x] Mobile search parity: `< md` header includes a Search toggle button that opens a clean expandable search bar (`text-base` input + clear + submit) so mobile users can search listings effortlessly.
- [x] Remove `alert('Thông báo sẽ có ở Sprint 5!')` in `Header.tsx`; replace Bell button with a clean Radix `DropdownMenu` popover displaying `"Chưa có thông báo mới"`.
- [x] `CategorySidebar.tsx`: export reusable `CategoryTree` for both desktop sticky sidebar and mobile `Sheet` drawer; replace verbose/system copy (`HỒ SƠ PHÂN LOẠI`, `Mục lục tài liệu sinh viên`, `TẤT CẢ TÀI LIỆU`, `từ máy chủ`, `trong hệ thống`) with concise copy (`Danh mục`, `Tất cả tin đăng`, `Không thể tải danh mục` + `Thử lại`).
- [x] `CommunitySidebar.tsx`: export reusable `CommunityDirectory` so desktop `xl` sidebar and `< xl` mobile/tablet `Sheet` share the same student search & school filter without duplication.
- [x] `Footer.tsx`: compact single-row responsive footer with `© 2026 Chợ Sinh Viên`, removing `TRƯỜNG THỬ NGHIỆM` and dead `#about`/`#terms`/`#support` placeholder links.

## Implementation Steps

1. Refactor `CategorySidebar.tsx` to cleanly separate `CategoryTree` content from the `<aside>` wrapper, update labels and error/empty states, and add a `Thử lại` button on query error.
2. Refactor `CommunitySidebar.tsx` to export `CommunityDirectory` content, normalize spacing/typography (`text-sm`/`text-xs`), and ensure touch targets ≥ `44px` on mobile.
3. Rebuild `Header.tsx` with unified `max-w-7xl mx-auto px-4 sm:px-6 lg:px-8`, desktop search bar, mobile expandable search bar, Title Case nav buttons, Bell `DropdownMenu` empty popover, and Avatar `DropdownMenu` (Profile, Edit Profile, Logout).
4. Update `Footer.tsx` to a minimal, aligned production footer with no dead links or outdated year.
5. Update `MainLayout.tsx` to coordinate Header, Outlet, Footer, and overlays without inconsistent wrapper spacing.

## Todo

- [x] Refactor `CategorySidebar.tsx` with reusable `CategoryTree` and clean copy
- [x] Refactor `CommunitySidebar.tsx` with reusable `CommunityDirectory` and clean spacing
- [x] Rebuild `Header.tsx` with mobile search, Title Case nav, Bell popover, and Avatar dropdown
- [x] Simplify `Footer.tsx` (current year, no dead links or test labels)
- [x] Align `MainLayout.tsx` shell structure

## Verification

- `cd frontend && npm run lint && npm run build`
- Confirm `Header.tsx` has zero `alert(` calls and zero `Sprint` strings.

## Success Criteria

- Header, Sidebars, and Footer share identical container alignment; mobile users can search and log out directly from the header; all system/dev stub copy removed from layout components.
