---
phase: 4
title: "Phase 4: Kiểm thử & Xác minh E2E Strict P2P (0 Fallback)"
status: pending
priority: P1
effort: "1.5h"
dependencies: [1, 2, 3]
---

# Phase 4: Kiểm thử & Xác minh E2E Strict P2P (0 Fallback)

## Goal
Xác minh toàn bộ backend & frontend build/test xanh, đảm bảo `/ws` thuần Signaling và diễn tập đầy đủ các kịch bản lỗi mạng P2P để chứng minh không còn bất kỳ fallback nào.

## Files to Create / Modify
- Verify only (no new production files unless unit test fixes are needed):
  - `backend/src/main/java/com/chosinhvien/backend/messaging/`
  - `frontend/src/service/chat/`
  - `frontend/src/components/chat/`

## Requirements
- [ ] Backend unit/integration tests pass 100%, xác nhận `/ws` chỉ có `@MessageMapping` thuộc `WebRtcController` (`/webrtc.*`) và `CallSignalingController` (`/call.*`).
- [ ] Frontend `npm run lint` và `npm run build` pass không lỗi TypeScript.
- [ ] Toàn bộ 4 kịch bản E2E Strict P2P dưới đây đạt chuẩn.

## Implementation Steps
1. **Kiểm tra tĩnh & build tự động:**
   - Backend:
     ```bash
     cd backend && ./mvnw test && ./mvnw compile -B
     ```
   - Xác minh `/ws` không có nhánh chat fallback:
     ```bash
     grep -rn "@MessageMapping" backend/src/main/java/com/chosinhvien/backend/messaging/
     ```
   - Frontend:
     ```bash
     cd frontend && npm run lint && npm run build
     ```
2. **Diễn tập 4 kịch bản E2E (2 trình duyệt / 2 tài khoản A & B):**
   - **Kịch bản 1 — P2P hoạt động bình thường:**
     - A và B cùng mở cuộc trò chuyện → `PeerControls` hiện `Mesh P2P Trực tiếp` hoặc `WebRTC Relay · Ẩn IP`.
     - A gửi tin nhắn → B nhận ngay qua WebRTC DataChannel (<50ms) và sau đó `POST /api/v1/chat/messages/batch` lưu lịch sử xuống Postgres (F5 vẫn còn lịch sử).
   - **Kịch bản 2 — P2P bị lỗi mạng / chặn UDP+TURN hoặc B offline:**
     - Tắt tab của B hoặc ngắt kết nối WebRTC (ví dụ DevTools Network offline / chặn ICE) → `PeerControls` chuyển sang `Mất kết nối P2P` / `Đang kết nối P2P…`.
     - Ô gửi bị khóa hoặc nếu gọi `sendText` thì trả lỗi `P2P_UNAVAILABLE`.
     - Mở DevTools → tab **Network**: xác nhận **0** request `POST /api/v1/chat/messages/batch` và **0** frame nội dung chat trên `/ws`.
   - **Kịch bản 3 — Phục hồi P2P:**
     - B online lại, A bấm **"Thử kết nối lại"** trên `PeerControls` → P2P lên `CONNECTED` → A gửi tin lại bình thường.
   - **Kịch bản 4 — Video Call 1-1 & In-Call Chat:**
     - Gọi video 1-1 giữa A và B → `/ws` chỉ truyền `/call.*` signaling, media đi qua WebRTC/Coturn; chat trong cuộc gọi tuân thủ đúng trạng thái P2P.

## Todo
- [ ] Chạy `./mvnw test && ./mvnw compile -B` (Backend) và xác minh `@MessageMapping` trên `/ws`
- [ ] Chạy `npm run lint && npm run build` (Frontend)
- [ ] Thực hiện 4 kịch bản E2E (P2P OK, P2P lỗi mạng = 0 fallback, Reconnect P2P, Video Call + In-Call Chat)

## Verification
- `cd backend && ./mvnw test && ./mvnw compile -B`
- `cd frontend && npm run lint && npm run build`

## Success Criteria
- Toàn bộ build & test BE/FE xanh.
- Đã chứng minh trên DevTools Network: khi P2P lỗi mạng thì không nhắn tin được, không gửi `POST /api/v1/chat/messages/batch`, và không gửi nội dung chat qua `/ws`.
