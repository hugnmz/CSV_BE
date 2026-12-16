---
phase: 5
title: "Phase 5: Chat/Call UI, Zero System-Leak Copy & Responsive Verification"
status: todo
priority: P1
effort: 5h
dependencies: [1, 2, 3, 4]
---

# Phase 5: Chat/Call UI, Zero System-Leak Copy & Responsive Verification

## Overview

Polish all Chat and 1-1 Call surfaces for mobile/desktop ergonomics, eliminate 100% of exposed network/P2P/WebRTC/Relay/IndexedDB terminology from user-facing copy, and run full static, grep, lint, and build verification gates across the entire frontend.

## Files to Create / Modify

- Modify: `frontend/src/components/chat/PeerControls.tsx`
- Modify: `frontend/src/components/chat/ChatWindow.tsx`
- Modify: `frontend/src/components/chat/ChatBoxModal.tsx`
- Modify: `frontend/src/components/chat/ConversationDrawer.tsx`
- Modify: `frontend/src/components/chat/MiniChatCapsule.tsx`
- Modify: `frontend/src/components/chat/ChatFiles.tsx`
- Modify: `frontend/src/components/chat/chatMessageStatus.ts`
- Modify: `frontend/src/components/chat/VideoCallModal.tsx`
- Modify: `frontend/src/components/chat/IncomingCallModal.tsx`

## Requirements

- [x] **Zero System-Leak Chat & Call Copy:**
  - `PeerControls.tsx`: remove the technical status bar (`Mesh P2P Trực tiếp`, `WebRTC Relay · Ẩn IP`, `Tab khác đang quản lý P2P; tin vẫn được lưu IndexedDB`, `Đang bắt tay Mesh P2P…`, `Sẵn sàng kết nối P2P khi gửi tin`). Expose the privacy preference cleanly inside a Radix `DropdownMenu` in the chat header as **`Tăng cường quyền riêng tư`** (`Che giấu thông tin kết nối khi trò chuyện`).
  - `ChatWindow.tsx`: header status shows only **`Đang hoạt động`** / **`Đang kết nối...`** (remove `Sẵn sàng P2P`, remove redundant `Sinh viên` pill next to every name, simplify offline placeholder to `Nhập tin nhắn…`).
  - `chatMessageStatus.ts`: map `PEER_RECEIVED` → **`Đã gửi`**, `QUEUED`/`SENDING` → **`Đang gửi`**, `FAILED` → **`Chưa gửi được`** (remove `P2P tức thời`, `Đang chờ mạng`).
  - `ChatFiles.tsx`: replace `HASHING`/`UPLOADING`/`SCANNING`/`TRANSFERRING` labels (`Đang chuẩn bị`, `Đang tối ưu hóa`, `Đang truyền P2P`) with neutral **`Đang tải...`** / **`Đang gửi tệp`**.
  - `VideoCallModal.tsx` & `IncomingCallModal.tsx`: replace `Đang chat P2P với...`, `P2P Trực tiếp`, `Relay ẩn IP`, `Chuyển tiếp qua máy chủ Relay (bảo mật hơn với người lạ)` with **`Tin nhắn trong cuộc gọi`**, **`Chế độ riêng tư`**, **`Tăng cường quyền riêng tư cho cuộc gọi này`**.
- [x] **Responsive Chat & Drawer Ergonomics:**
  - `ConversationDrawer.tsx`: migrate onto Radix `Sheet` (accessible backdrop, ESC, scroll lock); concise title **`Tin nhắn`** (remove `Hộp Thư Trao Đổi` / `Trò chuyện & gọi video trực tiếp 1-1`).
  - `ChatWindow.tsx` & `ChatBoxModal.tsx`: responsive sizing on narrow viewports (`w-[calc(100vw-1rem)] sm:w-[380px]`), `text-base sm:text-sm` message input, ≥ `40px–44px` touch targets for header/send/attachment controls.
- [x] **Final Verification Gates:**
  - Zero matches for leaked internal terms in user-facing JSX/TSX strings across `frontend/src/pages` and `frontend/src/components`.
  - `cd frontend && npm run lint && npm run build` passes cleanly with zero errors.

## Implementation Steps

1. Refactor `PeerControls.tsx` into a compact privacy menu item (`PeerPrivacyMenuItem` or clean Radix `DropdownMenu` control) with zero technical transport strings.
2. Update `ChatWindow.tsx`, `ChatBoxModal.tsx`, `MiniChatCapsule.tsx`, and `ConversationDrawer.tsx` (Radix `Sheet`) with responsive sizing, aligned tokens, and clean copy.
3. Update `chatMessageStatus.ts`, `ChatFiles.tsx`, `VideoCallModal.tsx`, and `IncomingCallModal.tsx` to strip all P2P/Relay/WebRTC/scanning jargon while preserving all underlying call/transfer behavior.
4. Run full grep audit across `frontend/src/pages` and `frontend/src/components` for leaked system keywords, emojis-as-icons, and `alert(`.
5. Run `cd frontend && npm run lint && npm run build` and verify zero TypeScript or oxlint issues.

## Todo

- [x] Refactor `PeerControls.tsx` into clean privacy menu control (remove P2P/IndexedDB/WebRTC status bar)
- [x] Update `ChatWindow.tsx`, `ChatBoxModal.tsx`, `MiniChatCapsule.tsx`, and `ConversationDrawer.tsx` (Radix `Sheet`)
- [x] Sanitize copy in `chatMessageStatus.ts`, `ChatFiles.tsx`, `VideoCallModal.tsx`, and `IncomingCallModal.tsx`
- [x] Run system-leak grep audit across `frontend/src/pages` and `frontend/src/components`
- [x] Run `cd frontend && npm run lint && npm run build`

## Verification

- `grep -rnE "máy chủ|backend|kiểm dịch|tối ưu hóa|xác nhận tệp|P2P|WebRTC|Relay|IndexedDB|Sprint|alert\(" frontend/src/pages frontend/src/components` (expect 0 user-facing matches)
- `cd frontend && npm run lint && npm run build`

## Success Criteria

- Chat & Call UI is responsive and accessible; zero internal transport/storage/upload steps appear anywhere in the UI; lint and production build pass cleanly.
