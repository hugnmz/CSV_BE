---
phase: 2
title: "Phase 2: Chặn HTTP Fallback trong ChatOutboxService & ChatFileService"
status: pending
priority: P1
effort: "2h"
dependencies: [1]
---

# Phase 2: Chặn HTTP Fallback trong ChatOutboxService & ChatFileService

## Goal
Đảm bảo `ChatOutboxService` và `ChatFileService` tuyệt đối không fallback gửi/nhận tin qua HTTP khi P2P không khả dụng: chỉ lưu IndexedDB & đẩy batch persist lên server **sau khi** tin đã truyền thành công qua WebRTC DataChannel.

## Files to Create / Modify
- Modify: `frontend/src/types/chat.types.ts`
- Modify: `frontend/src/service/chat/ChatOutboxService.ts`
- Modify: `frontend/src/service/chat/ChatFileService.ts`

## Requirements
- [ ] `SendTextResult` trong `chat.types.ts` bổ sung mã lỗi `'P2P_UNAVAILABLE' | 'P2P_SEND_FAILED'`.
- [ ] `ChatOutboxService.enqueue()` gọi `peerRuntime.sendChat(payload, createdAt)` **trước** khi ghi IndexedDB hoặc gọi `this.tick()`. Nếu kết quả `ok === false`, trả ngay lỗi `{ ok: false, code: peerResult.code }` — không lưu outbox, không upsert pending message lên UI, không gọi `POST /api/v1/chat/messages/batch`.
- [ ] `ChatOutboxService` không dùng polling định kỳ 30s (`cycles % 10 === 0`) để thay thế kênh nhận tin P2P realtime; `inbox`/`sync` chỉ chạy khi khởi tạo phiên (F5/login) để nạp lịch sử đã lưu trước đó.
- [ ] `ChatFileService.send()` kiểm tra `peerRuntime.isConversationReady(conversationId)` ngay từ đầu (trước khi upload file lên S3/quarantine) và trước khi gọi `sendAttachment()`. Nếu P2P chưa sẵn sàng thì báo lỗi `P2P_UNAVAILABLE` ngay.

## Implementation Steps
1. **Cập nhật `frontend/src/types/chat.types.ts`:**
   - Thêm `'P2P_UNAVAILABLE' | 'P2P_SEND_FAILED'` vào union `code` của `SendTextResult`.
2. **Cập nhật `frontend/src/service/chat/ChatOutboxService.ts`:**
   - Trong `enqueue(conversationId, raw, attachmentId)`:
     - Kiểm tra `session`, `controller`, `this.current(...)` và validate nội dung.
     - Tạo `clientMessageId`, `createdAt`, `payload`.
     - Gọi `const p2p = peerRuntime.sendChat(payload, createdAt);`
     - Nếu `!p2p.ok`: trả về `{ ok: false, code: p2p.code }` ngay lập tức.
     - Chỉ khi `p2p.ok === true`: mới gọi `await this.db.enqueue(...)`, `upsertPending(...)`, `peerRuntime.notifyQueued()`, và `void this.tick()` để persist lịch sử bất đồng bộ qua `POST /api/v1/chat/messages/batch` → RabbitMQ → Postgres.
   - Trong vòng lặp `setInterval(..., 3000)` tại `start()`:
     - Chỉ dùng để flush các tin đã gửi P2P thành công nhưng chưa kịp persist lên DB (ví dụ server restart tạm thời).
     - Xóa dòng `if (++cycles % 10 === 0) this.syncRevision++;` để bỏ cơ chế HTTP polling 30s làm fallback nhận tin realtime.
   - Trong `reconnect()`: chỉ tăng `syncRevision` khi vừa mở phiên / khôi phục sau reload (không ép poll nhận tin mới thay P2P).
3. **Cập nhật `frontend/src/service/chat/ChatFileService.ts`:**
   - Ở đầu hàm `send(conversationId, file)`: kiểm tra `if (!peerRuntime.isConversationReady(conversationId))` → cập nhật task stage `'FAILED'` với thông báo `'Chưa có kết nối P2P. Không thể gửi tệp.'` và thoát ngay (không tốn băng thông upload S3/ClamAV).
   - Trong `catch`: map lỗi `'P2P_UNAVAILABLE'` / `'P2P_SEND_FAILED'` sang thông báo P2P rõ ràng.

## Todo
- [ ] Thêm `P2P_UNAVAILABLE` và `P2P_SEND_FAILED` vào `SendTextResult` trong `chat.types.ts`
- [ ] Đảo thứ tự `ChatOutboxService.enqueue()`: bắt buộc `peerRuntime.sendChat()` thành công trước khi ghi IndexedDB / gọi HTTP batch
- [ ] Bỏ `cycles % 10 === 0` HTTP sync polling trong `ChatOutboxService.start()`
- [ ] Thêm guard `peerRuntime.isConversationReady(conversationId)` ở đầu `ChatFileService.send()`

## Verification
- `cd frontend && npm run lint && npm run build`
- Kiểm tra bằng grep rằng không có đường gọi `chatSyncApi.sendBatch` nào chạy trước `peerRuntime.sendChat`.

## Success Criteria
- Gửi tin nhắn khi P2P chưa `CONNECTED` không tạo bất kỳ bản ghi nào trong IndexedDB và không phát sinh request `POST /api/v1/chat/messages/batch`.
- Gửi file khi P2P chưa `CONNECTED` bị từ chối ngay trước bước upload lên S3.
