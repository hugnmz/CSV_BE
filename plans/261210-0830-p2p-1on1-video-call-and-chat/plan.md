---
title: "WebRTC Mesh P2P 1-1 Video Call, Chat 1-1 & RabbitMQ Micro-Batch Persistence"
description: "Hoàn thiện Chat 1-1 & Video/Audio Call 1-1 thuần WebRTC Mesh P2P (WebSocket chỉ làm Signaling), lưu trữ chống mất mạng qua IndexedDB + RabbitMQ Sharded Quorum Queues gom batch xuống PostgreSQL."
status: pending
priority: P1
effort: "3-4d"
tags: [feature, webrtc, p2p, rabbitmq, batch-persistence, websocket, coturn, backend, frontend]
blockedBy: []
blocks: []
created: 2026-12-10
---

# WebRTC Mesh P2P 1-1 Video Call, Chat 1-1 & RabbitMQ Micro-Batch Persistence

## Overview

Cải tổ và hoàn thiện trọn bộ **Chat 1-1 P2P + Video/Audio Call 1-1 P2P + Lưu trữ bất đồng bộ qua RabbitMQ** cho Chợ Sinh Viên. Loại bỏ hoàn toàn các nhánh gửi tin cũ rườm rà (Redis Stream legacy, polling DB outbox 500ms, Read/Delivered Receipts phức tạp), đưa kiến trúc về **3 mặt phẳng độc lập, tinh gọn**:

### Kiến trúc mục tiêu (3 Decoupled Planes)

```text
1. SIGNALING PLANE (Persistent STOMP WebSocket /ws — 0 byte nội dung chat đi qua WS!)
   ├── /user/queue/webrtc-signals ──► PeerBus (Báo hiệu SDP/ICE cho Chat/File DataChannel)
   └── /user/queue/call-signals   ──► CallBus (Báo hiệu SDP/ICE cho Video/Audio Call 1-1)

2. REALTIME MEDIA & DATA PLANE (WebRTC Mesh P2P + Coturn STUN/TURN Fallback)
   ├── PeerConnectionManager (RTCDataChannel: gửi thẳng Chat TEXT/FILE <20ms, outboundQueue + LRU 8 links)
   └── CallManager           (RTCPeerConnection độc lập: Early Offer, iceCandidatePoolSize: 4, max-bundle)

3. DURABILITY & BATCH STORAGE PLANE (IndexedDB -> RabbitMQ Shards -> JDBC Batch Postgres)
   Browser IndexedDB Outbox (QUEUED, giữ clientMessageId chống mất mạng)
     ──► HTTP POST /api/v1/chat/messages/batch (0 hit DB nhờ cache membership, Publisher Confirm -> SENT ✓)
     ──► RabbitMQ DirectExchange "chat.persist.exchange"
           ├── chat.persist.q0..q3 (4 Quorum Shards theo hash(convId)%4 + x-single-active-consumer)
           └── ChatPersistBatchWorker (Gom <=100 tin HOẶC 500ms -> 1 JDBC Batch Transaction -> PostgreSQL)
```

## Brainstorm Contract

- **Outcome:**
  - **Chat 1-1:** Gửi tin realtime 100% qua **WebRTC Mesh P2P DataChannel** (có hàng đợi đệm không rớt tin đầu tiên, tự xoay vòng LRU khi mở 10–20+ đoạn hội thoại); lưu bền vững qua **IndexedDB → RabbitMQ 4-Shard Quorum Queues → Micro-batch PostgreSQL** với trạng thái gọn nhẹ `QUEUED → SENT` (*Đã gửi ✓*).
  - **Call Video/Audio 1-1:** Gọi 1-1 độ trễ thấp (< 0.5s sau khi bấm *Nghe*), hỗ trợ **Chat 1-1 P2P & gửi file ngay bên trong màn hình cuộc gọi**, thu nhỏ **Floating PiP**, và tự đẩy thẻ lịch sử cuộc gọi (`kind = "CALL"`) vào chính hàng đợi RabbitMQ.
- **Constraints:**
  - Chạy vừa ngân sách tài nguyên EC2 `c7i-flex.large` (4 GB RAM gồm Spring Boot, Postgres 16, Redis 7, ES, RabbitMQ 3.13, ClamAV, Coturn).
  - Bảo đảm thứ tự `sequenceNumber` tăng dần theo từng `conversationId` nhờ định tuyến `hash(conversationId) % 4` + `x-single-active-consumer: true` và lọc trùng `client_message_id` trước khi cấp sequence.
  - Chặn lộ IP qua nháy máy: khóa tuyệt đối chiều **Callee → Caller ICE** ở cả FE & BE trước khi người nhận bấm `ACCEPT`.
  - Tuân thủ Flyway Expand-and-Contract trong CI (không `DROP TABLE`/`DROP COLUMN`, dùng migration cộng thêm `V16` bật cutover `chat_rollout`) và giới hạn bitrate video ≤ 1.2 Mbps bảo vệ băng thông Coturn AWS.
- **Non-goals:**
  - Tạm bỏ qua trạng thái *Đã nhận / Đã xem* (`DELIVERED / READ` receipts & watermarks).
  - Tạm chưa xử lý tự phục hồi nhảy mạng giữa cuộc gọi (`ICE_RESTART` / reconnect grace timer 30s); mất STOMP session khi đang gọi sẽ đóng cuộc gọi sạch (`ENDED(DISCONNECTED)`).
  - Không làm gọi nhóm ≥ 3 người (SFU), SIP/PSTN, hoặc Web Push khi đóng hẳn trình duyệt.
- **Acceptance criteria:**
  - 0 gói nội dung tin nhắn chat đi qua `/ws`; 100 tin nhắn liên tiếp được gom vào 1–2 JDBC batch transactions qua RabbitMQ thay vì 100 DB transactions rời rạc.
  - Rớt mạng / F5 nhanh trong cửa sổ 500ms vẫn hiển thị nguyên vẹn tin vừa gửi từ IndexedDB và tự đồng bộ `QUEUED → SENT` không mất, không trùng.
  - Gọi Video 1-1 xuyên NAT/Coturn lên hình < 0.5s sau khi bấm *Nghe*, 0 Callee ICE rò rỉ trước `ACCEPT`, xử lý đúng `GLARE_LOSE` và đa tab `ACCEPTED_ELSEWHERE`, chat 1-1 P2P ngay trong lúc gọi mượt mà.
- **Extension trace:** Khi giai đoạn sau bổ sung (1) *Đã xem (`READ` watermark)* hoặc (2) *Tự phục hồi nhảy mạng Wi-Fi → 4G (`ICE_RESTART`)*: (1) chỉ cần thêm 1 queue gom batch `chat.watermarks` độc lập không đụng tới 4 shard `chat.persist.q0..q3`; (2) giữ nguyên `/user/queue/call-signals` và quy tắc Caller-only Offerer, chỉ thay nhánh `SessionDisconnectEvent` bằng grace timer 25s + `CALL_RESUME` / `NEED_ICE_RESTART`.

## Goals

| # | Goal | Priority |
|---|---|---|
| 1 | Bổ sung `rabbitmq-dev` + `coturn-dev`, Flyway `V16` cutover và dọn sạch code chat legacy / polling outbox / read receipts | P1 |
| 2 | Xây dựng RabbitMQ 4-Shard Quorum Queues + `ChatIngestService` (0 hit DB) + `ChatPersistBatchWorker` (100 tin / 500ms JDBC Batch) | P1 |
| 3 | Nâng cấp Frontend Mesh P2P Chat (`outboundQueue` tin đầu + LRU 8 links + mặc định P2P) & `ChatOutboxService` (`IndexedDB → SENT`) | P1 |
| 4 | Xây dựng Backend Video/Audio Call 1-1 (`CallSignalPolicy`, `CallSessionService`, Glare/Multi-tab, `CallHistoryRecorder` qua RabbitMQ) | P1 |
| 5 | Xây dựng Frontend `CallBus`, `callStore`, `CallSoundEffects` và WebRTC `CallManager` (Early Offer + Pre-warm ICE) | P1 |
| 6 | Xây dựng UI Video Call 1-1 (`IncomingCallModal`, `VideoCallModal`, In-Call P2P Chat Panel, Floating PiP, `CallMessageCard`) | P1 |
| 7 | Kiểm thử tự động BE/FE, diễn tập 6 kịch bản E2E (RabbitMQ Batch + P2P Chat + Video Call + Coturn) & tài liệu vận hành | P1 |

## Phases

| # | Phase | Status |
|---|---|---|
| 1 | [Phase 1: Hạ tầng Dev (RabbitMQ + Coturn), Flyway Cutover & Dọn Sạch Code Cũ](./phase-01-start.md) | Todo |
| 2 | [Phase 2: Backend RabbitMQ Sharded Quorum Queues & Micro-Batch DB Persistence](./phase-02-backend-rabbitmq-sharded-batch-persistence.md) | Todo |
| 3 | [Phase 3: Frontend Mesh P2P Chat (Outbound Queue + LRU) & IndexedDB Outbox](./phase-03-frontend-mesh-p2p-chat-and-indexeddb-outbox.md) | Todo |
| 4 | [Phase 4: Backend Call Signaling Policy, Session Engine & Call History qua RabbitMQ](./phase-04-backend-call-signaling-and-session-engine.md) | Todo |
| 5 | [Phase 5: Frontend CallBus, WebRTC CallManager Engine & Âm Báo](./phase-05-frontend-call-signaling-and-webrtc-engine.md) | Todo |
| 6 | [Phase 6: Giao Diện Video Call 1-1, Chat P2P Trong Cuộc Gọi, Floating PiP & Lịch Sử](./phase-06-frontend-video-call-ui-and-incall-chat.md) | Todo |
| 7 | [Phase 7: Kiểm Thử E2E Toàn Diện (RabbitMQ + Mesh P2P Chat + Video Call) & Rollout](./phase-07-e2e-verification-and-rollout.md) | Todo |

## Success Criteria

- [ ] Toàn bộ code gửi chat cũ (Redis Stream, STOMP `/app/chat.send`, DB polling outbox 500ms, Read Receipts) được dọn sạch; BE compile & pass toàn bộ unit/slice tests (`./mvnw test && ./mvnw compile -B`).
- [ ] FE build & lint xanh (`npm run lint && npm run build`); WebSocket chỉ còn phục vụ thuần Signaling.
- [ ] Chat 1-1 gửi realtime qua WebRTC DataChannel (không rớt tin đầu, xoay vòng mượt >10 hội thoại bằng LRU) và gom batch lưu Postgres qua 4 RabbitMQ Quorum Shards (100 tin / 500ms mỗi transaction).
- [ ] Video/Audio Call 1-1 P2P + Coturn fallback hoạt động trọn vẹn kèm ngăn Chat 1-1 P2P ngay trong cuộc gọi, Floating PiP, chống lộ IP trước `ACCEPT`, xử lý `GLARE_LOSE` / `ACCEPTED_ELSEWHERE`, và ghi thẻ lịch sử `CALL` qua RabbitMQ.

<!-- slug: p2p-1on1-video-call-and-chat -->
