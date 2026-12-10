---
phase: 6
title: "Phase 6: Giao Diện Video Call 1-1, Chat P2P Trong Cuộc Gọi, Floating PiP & Thẻ Lịch Sử"
status: todo
priority: P1
effort: "5h"
dependencies: [3, 5]
---

# Phase 6: Giao Diện Video Call 1-1, Chat P2P Trong Cuộc Gọi, Floating PiP & Thẻ Lịch Sử

## Goal

Hoàn thiện giao diện gọi Video/Audio 1-1 (`IncomingCallModal`, `VideoCallModal`), tích hợp **ngăn Chat 1-1 P2P trực tiếp bên trong cửa sổ cuộc gọi** (dùng chung `ChatOutboxService` + `PeerConnectionManager`), chế độ thu nhỏ **Floating PiP**, nút gọi trên `ChatWindow`, và thẻ lịch sử cuộc gọi `CallMessageCard`.

## Architecture & Key Decisions

- **Nhận chuông toàn cục (`CallViewport` trong `MainLayout`):** Đặt `<CallViewport />` cạnh `<ChatBoxModal />` tại [MainLayout.tsx](file:///home/hung/Documents/SecondHandProject/chosinhvien/frontend/src/components/layout/MainLayout.tsx) để user nhận được cuộc gọi ở bất kỳ trang nào.
- **Chat Video 1-1 thuần P2P + RabbitMQ Outbox:** Ngăn `InCallChatPanel` bên trong `VideoCallModal` dùng trực tiếp `chatOutboxService.sendText` / `ChatFileButton` đã hoàn thiện ở Phase 3 — tin nhắn gửi trong lúc gọi bay thẳng sang đối phương qua `RTCDataChannel` P2P (`< 20ms`) và đồng bộ xuống RabbitMQ → Postgres (`Đã gửi ✓`), hiển thị nhất quán ở cả màn hình gọi lẫn hộp chat ngoài.
- **Floating PiP không đè lên thanh Chat Dock:** Khi thu nhỏ `isMinimized === true`, khung video nổi ở `bottom-20 right-4 z-[60]` (hoặc góc trên phải trên màn nhỏ) để user vừa nhìn hình đối phương vừa xem trang sản phẩm và gõ trên `ChatBoxModal`.

## Files to Create / Modify

- Create: `frontend/src/components/chat/IncomingCallModal.tsx`
- Create: `frontend/src/components/chat/VideoCallModal.tsx`
- Create: `frontend/src/components/chat/CallMessageCard.tsx`
- Create: `frontend/src/components/chat/CallViewport.tsx`
- Modify: `frontend/src/components/chat/ChatWindow.tsx`
- Modify: `frontend/src/components/layout/MainLayout.tsx`

## Tasks & Steps

1. **Tạo `IncomingCallModal.tsx`:**
   - [x] Hiển thị avatar, tên người gọi, nhãn `Cuộc gọi Video 1-1` / `Cuộc gọi Thoại 1-1`, checkbox tùy chọn *"Ẩn địa chỉ IP của tôi (qua máy chủ Relay)"*, nút Từ chối và Nghe máy.
2. **Tạo `VideoCallModal.tsx` (Full View + In-Call 1-1 P2P Chat + Floating PiP):**
   - [x] Khung video đối phương (`autoPlay playsInline`) + khung tự soi nhỏ (`autoPlay playsInline muted` + lật gương `scale-x-[-1]`), fallback sang giao diện Avatar + hiệu ứng âm thanh khi gọi Audio hoặc tắt cam.
   - [x] Hiển thị trạng thái rõ ràng (`"Đang đổ chuông..."` → `"Đang kết nối..."` → đồng hồ `MM:SS` + badge `P2P Trực tiếp` / `Relay ẩn IP`).
   - [x] Cụm nút điều khiển: Tắt/bật Mic, Tắt/bật Cam, **Mở/đóng Chat 1-1** (kèm badge báo tin P2P mới), Thu nhỏ PiP, và Cúp máy.
   - [x] Ngăn `InCallChatPanel` bên phải màn hình gọi: hiển thị lịch sử + tin realtime P2P, ô nhập chữ + nút gửi file P2P (`ChatFileButton`), và trạng thái `Đã gửi ✓`.
   - [x] Chế độ thu nhỏ `Floating PiP` gọn nhẹ, tự gắn lại `srcObject` cho thẻ `<video>` khi chuyển qua lại giữa Full ↔ PiP.
3. **Tạo `CallMessageCard.tsx` & cập nhật `ChatWindow.tsx`:**
   - [x] Thêm nút **Gọi thoại** (`Phone`) và **Gọi video** (`Video`) trên thanh tiêu đề của `ChatWindow.tsx`.
   - [x] Render các tin nhắn có `msg.kind === 'CALL'` bằng `CallMessageCard` (icon trạng thái, thời lượng cuộc gọi, nút **Gọi lại**).
4. **Tạo `CallViewport.tsx` & gắn vào `MainLayout.tsx`:**
   - [x] Điều phối hiển thị `IncomingCallModal`, `VideoCallModal`, và thông báo ngắn (2.5s) khi cuộc gọi kết thúc (`BUSY`, `REJECTED`, `TIMEOUT`, `PEER_OFFLINE`, `DISCONNECTED`).

## Pitfalls & Security Guards

- Luôn đặt `muted` trên thẻ `<video>` hiển thị `localStream` để triệt tiêu tiếng hú/vọng âm thanh của chính người nói.
- Gắn lại `videoElement.srcObject = stream` trong `useEffect` phụ thuộc cả `isMinimized` để chuyển sang PiP không bị màn hình đen.

## Verification

- `cd frontend && npm run lint && npm run build`
