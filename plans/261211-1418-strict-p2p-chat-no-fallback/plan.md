---
title: "Strict P2P 1-1 Chat (Loại bỏ mọi fallback khi P2P lỗi mạng)"
description: "Cứng hóa kiến trúc Chat 1-1 & Video Call 1-1 thuần WebRTC P2P: loại bỏ hoàn toàn HTTP outbox fallback, outbound queue ngầm và trạng thái FALLBACK; khi P2P lỗi mạng hoặc chưa kết nối thì từ chối gửi tin; WebSocket (/ws) chỉ phục vụ Signaling & tín hiệu trạng thái."
status: pending
priority: P1
effort: "1d"
tags: [webrtc, p2p, chat, signaling, frontend, backend]
created: 2026-12-11
---

# Strict P2P 1-1 Chat (Loại bỏ mọi fallback khi P2P lỗi mạng)

## Overview

Hiện trạng đã xác minh từ codebase:
- **Backend `/ws` (`WebSocketConfig`, `WebRtcController`, `CallSignalingController`)** đã **không** chuyển tiếp nội dung tin nhắn chat — chỉ xử lý Signaling (`/webrtc.*`, `/call.*`).
- **Frontend** vẫn còn 2 cơ chế "fallback ẩn" khiến tin nhắn vẫn gửi/nhận được khi P2P lỗi mạng hoặc đối phương chưa nối P2P:
  1. `ChatOutboxService.enqueue()` luôn nhận tin vào IndexedDB rồi đẩy `POST /api/v1/chat/messages/batch` (và bên nhận poll `/inbox` + `/sync` mỗi 30s) bất kể `peerRuntime.sendChat()` có truyền được qua DataChannel hay không.
  2. `PeerConnectionManager` giữ `outboundQueues` đệm tin khi kênh P2P chưa mở, `peerStore` giữ trạng thái `'FALLBACK'`, và UI (`ChatWindow`, `VideoCallModal`, `ChatFileService`) vẫn cho bấm gửi khi không có P2P.

Kế hoạch này đưa toàn bộ luồng Chat 1-1 về **Strict P2P-Only**: **chỉ gửi được tin nhắn (và file chat) khi WebRTC DataChannel (`chat-control`) đang `CONNECTED` & `verified`**. Nếu P2P lỗi mạng / chưa kết nối → **từ chối gửi ngay, báo lỗi rõ ràng, 0 fallback qua WS hay HTTP**.

### Luồng mục tiêu (Strict P2P)

```text
1. SIGNALING (/ws STOMP): Chỉ phục vụ /webrtc.* (SDP/ICE/owner lease) & /call.* (video call signaling).
2. SEND GATE (Frontend):
   User bấm Gửi ──► Kiểm tra PeerConnectionManager.canTransmit(conversationId)
                      ├─ FALSE (P2P lỗi / chưa kết nối / mất mạng)
                      │    └──► TỪ CHỐI NGAY (P2P_UNAVAILABLE / P2P_SEND_FAILED)
                      │         • Không ghi IndexedDB outbox
                      │         • Không gọi POST /api/v1/chat/messages/batch
                      └─ TRUE (DataChannel open & verified)
                           ├──► RTCDataChannel.send(frame) (Realtime P2P tới đối phương)
                           └──► Chỉ sau khi send() thành công mới enqueue persist lịch sử (RabbitMQ -> Postgres)
```

## Constraints & Non-goals

- **Constraints:** Không phá vỡ luồng Video/Audio Call 1-1 (`CallManager`, `CallSignalingController`), không đụng schema DB hay Flyway migrations, giữ nguyên cơ chế lưu lịch sử bất đồng bộ sau khi P2P đã truyền thành công.
- **Non-goals:** Không thay đổi cấu hình Coturn/STUN/TURN trên AWS; không xây lại giao thức WebRTC signaling ở backend; không xóa API lịch sử (`GET /api/v1/chat/conversations/{id}/messages`) dùng khi tải lại trang.
- **Extension trace:** Nếu sau này cần bật lại chế độ "gửi tin khi đối phương offline" theo tùy chọn sản phẩm, chỉ cần thêm 1 policy flag `strictP2P` tại ranh giới `ChatOutboxService.enqueue()` và `PeerRuntime.sendChat()` — hợp đồng `PeerConnectionManager` và `/ws` Signaling giữ nguyên.

## Goals

| # | Goal | Priority |
|---|---|---|
| 1 | Cứng hóa tầng WebRTC P2P (`PeerConnectionManager`, `PeerRuntime`, `peerStore`): xóa `FALLBACK` & `outboundQueues`, trả kết quả gửi đồng bộ | P1 |
| 2 | Chặn HTTP fallback trong `ChatOutboxService` & `ChatFileService`: chỉ persist sau khi P2P gửi thành công, bỏ polling 30s giả lập realtime | P1 |
| 3 | Cập nhật UI Chat 1-1, In-Call Chat (`VideoCallModal`) & `PeerControls`: khóa/báo lỗi khi mất P2P và thêm nút thử kết nối lại P2P | P1 |
| 4 | Kiểm thử hồi quy BE/FE & xác minh E2E Strict P2P (0 fallback qua WS/HTTP khi mạng P2P lỗi) | P1 |

## Phases

| # | Phase | Status |
|---|---|---|
| 1 | [Phase 1: Cứng hóa tầng WebRTC P2P Transport Gate](./phase-01-start.md) | Pending |
| 2 | [Phase 2: Chặn HTTP Fallback trong ChatOutboxService & ChatFileService](./phase-02-strict-outbox-and-file-gate.md) | Pending |
| 3 | [Phase 3: Cập nhật UI Chat 1-1, In-Call Chat & PeerControls](./phase-03-chat-ui-and-incall-feedback.md) | Pending |
| 4 | [Phase 4: Kiểm thử & Xác minh E2E Strict P2P (0 Fallback)](./phase-04-verification-and-regression-gates.md) | Pending |

## Success Criteria

- [ ] Khi WebRTC DataChannel chưa `CONNECTED` hoặc bị lỗi mạng, bấm gửi tin nhắn (text hoặc file, ở cả `ChatWindow` và `VideoCallModal`) bị chặn/báo lỗi ngay (`P2P_UNAVAILABLE` / `P2P_SEND_FAILED`), **0** bản ghi mới vào IndexedDB outbox và **0** request `POST /api/v1/chat/messages/batch`.
- [ ] Không còn trạng thái `'FALLBACK'` trong `peerStore.ts` / `PeerConnectionManager.ts` và không còn `outboundQueues` đệm tin khi P2P chưa sẵn sàng.
- [ ] Backend `/ws` xác nhận chỉ có `/webrtc.*` và `/call.*`; `./mvnw test && ./mvnw compile -B` và `npm run lint && npm run build` đều xanh.

<!-- slug: strict-p2p-chat-no-fallback -->
