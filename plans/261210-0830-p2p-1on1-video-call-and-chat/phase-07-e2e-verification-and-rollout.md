---
phase: 7
title: "Phase 7: Kiểm Thử E2E Toàn Diện (RabbitMQ + Mesh P2P Chat + Video Call) & Rollout"
status: todo
priority: P1
effort: "3h"
dependencies: [4, 6]
---

# Phase 7: Kiểm Thử E2E Toàn Diện (RabbitMQ + Mesh P2P Chat + Video Call) & Rollout

## Goal

Kiểm định tự động toàn bộ Backend & Frontend, diễn tập 6 kịch bản E2E thực tế cho cả **Mesh P2P Chat + RabbitMQ Micro-Batch Persistence** lẫn **1-1 Video Call + Coturn Relay**, và cập nhật tài liệu vận hành trong `CLAUDE.md`.

## Files to Create / Modify

- Modify: `CLAUDE.md` (cập nhật kiến trúc Chat P2P + RabbitMQ 4-Shard Batch Persistence + Video Call 1-1 và danh sách biến môi trường dev/prod)

## Tasks & Steps

1. **Cập nhật tài liệu kiến trúc & môi trường (`CLAUDE.md`):**
   - [ ] Cập nhật mô tả hạ tầng `docker-compose.dev.yml` (thêm `rabbitmq-dev` `:5672/:15672` và `coturn-dev` `:3478`), bỏ ghi chú cờ `CHAT_DURABLE_ENABLED` cũ, bổ sung `CHAT_PEER_ENABLED`, `CHAT_DIRECT_ENABLED`, `CHAT_CALL_ENABLED`, `app.chat.rabbit.*`.
2. **Chạy toàn bộ cổng kiểm tra tự động (Automated Gates):**
   - [ ] Backend: `cd backend && ./mvnw test && ./mvnw compile -B`
   - [ ] Frontend: `cd frontend && npm run lint && npm run build`
3. **Diễn tập 6 kịch bản E2E trên 2 trình duyệt độc lập (Chrome + Firefox/Incognito):**
   - [ ] **Kịch bản 1 — Thuần Mesh P2P Chat + Chống rớt tin đầu + Xoay vòng LRU:** Mở tab DevTools → Network → `/ws`, gửi tin nhắn đầu tiên và các tin tiếp theo giữa A và B → xác nhận **0 gói nội dung chat đi qua `/ws`**, tin đầu tiên không bị rơi khi DataChannel đang mở, và mở liên tiếp >8 cuộc hội thoại vẫn tự xoay vòng LRU mượt mà.
   - [ ] **Kịch bản 2 — RabbitMQ 4-Shard Micro-Batch Persistence & Chống mất mạng/F5 nhanh:** Bắn nhanh 50 tin nhắn → quan sát trên RabbitMQ UI (`http://localhost:15672`) các tin phân bổ đều vào `chat.persist.q0..q3` và được gom lưu xuống Postgres chỉ trong 1–2 batch transactions; thử F5 ngay trong < 200ms và thử rút mạng gõ 5 tin rồi cắm mạng lại → tin chuyển từ `Đang chờ gửi...` sang `Đã gửi ✓`, không mất, không trùng.
   - [ ] **Kịch bản 3 — Video Call 1-1 + Chat P2P Trong Cuộc Gọi + Floating PiP + Thẻ Lịch Sử:** A gọi Video cho B → B bấm Nghe → lên hình/tiếng 2 chiều < 0.5s; mở ngăn Chat 1-1 ngay trong màn hình gọi để nhắn tin & gửi file P2P; thu nhỏ sang PiP lướt tin đăng; cúp máy → cả 2 bên thấy ngay thẻ `CALL` kèm thời lượng (và F5 lại vẫn còn nguyên trong Postgres nhờ RabbitMQ worker).
   - [ ] **Kịch bản 4 — Chế độ Ẩn IP qua Coturn Relay:** Tích chọn *"Ẩn địa chỉ IP của tôi"* khi nhận cuộc gọi (hoặc tắt consent direct ở `PeerControls`) → kiểm tra qua `chrome://webrtc-internals` xác nhận candidate đang truyền là `typ relay` qua Coturn và video bitrate ≤ 1.2 Mbps.
   - [ ] **Kịch bản 5 — Audit Bảo mật Chống lộ IP trước khi Nghe:** Để máy B đổ chuông chưa bấm Nghe rồi bấm Từ chối → kiểm tra WS frames bên A xác nhận **0 gói ICE nào của B** từng được gửi sang A.
   - [ ] **Kịch bản 6 — Va chạm Glare, Đa Tab & Ngắt Tab:** A và B bấm Gọi cùng lúc → xử lý `GLARE_LOSE` mượt không báo `BUSY`; mở 2 tab của B, bấm Nghe ở Tab 1 → Tab 2 tắt chuông ngay (`ACCEPTED_ELSEWHERE`); đóng đột ngột tab A giữa cuộc gọi → tab B tự kết thúc và tắt đèn webcam trong ~1s.

## Pitfalls & Security Guards

- Trên EC2 production (`c7i-flex.large` 4 GB RAM), giữ số lượng shard Quorum Queue ở mức `4` (tổng ~80–100 MB RAM trên RabbitMQ) để đảm bảo dư địa RAM thoải mái cho Spring Boot, Postgres, Elasticsearch và ClamAV.

## Verification

- `cd backend && ./mvnw test && ./mvnw compile -B`
- `cd frontend && npm run lint && npm run build`
- 6/6 kịch bản E2E đạt yêu cầu trên môi trường chạy thật với `rabbitmq-dev` & `coturn-dev`.
