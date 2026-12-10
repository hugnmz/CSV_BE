---
phase: 3
title: "Phase 3: Frontend Mesh P2P Chat (Outbound Queue + LRU) & IndexedDB Outbox"
status: todo
priority: P1
effort: "5h"
dependencies: [1, 2]
---

# Phase 3: Frontend Mesh P2P Chat (Outbound Queue + LRU) & IndexedDB Outbox

## Goal

Chuyển toàn bộ chiều truyền tin nhắn chat realtime sang **100% WebRTC Mesh P2P DataChannel** (bỏ gửi/nhận tin chat qua WebSocket, có hàng đợi không rớt tin đầu và xoay vòng LRU cho 10–20+ hội thoại) kết hợp với **`ChatOutboxService` lưu IndexedDB → gom batch đẩy lên RabbitMQ API → chuyển trạng thái `SENT` (*Đã gửi ✓*)**.

## Architecture & Key Decisions

- **WebSocket thuần làm Signaling:** Xóa `RealtimeSession.sendText()` và xóa các subscriber `/user/queue/messages`, `/user/queue/receipts` trong [RealtimeSession.ts](file:///home/hung/Documents/SecondHandProject/chosinhvien/frontend/src/service/chat/RealtimeSession.ts). WebSocket `/ws` chỉ còn chở frame báo hiệu cho `PeerBus` và `CallBus`.
- **Sửa lỗi rớt tin đầu tiên trên P2P DataChannel:** Thay hàm `preview()` cũ trong [PeerConnectionManager.ts](file:///home/hung/Documents/SecondHandProject/chosinhvien/frontend/src/service/chat/PeerConnectionManager.ts) bằng `sendChat(frame)` hỗ trợ cả `TEXT` và `FILE`. Nếu kênh DataChannel của `conversationId` chưa mở, tự kích hoạt `open(conversationId)` và giữ tin trong `outboundQueue` (tối đa 32 tin/hội thoại), xả theo đúng thứ tự FIFO ngay khi `control.onopen` + xác thực link hoàn tất.
- **Xoay vòng LRU khi mở nhiều hội thoại (5, 10, 20+ đoạn chat):** Khi số kết nối P2P chạm ngưỡng `owner.maxPeerLinks` (8), `PeerConnectionManager.open()` không từ chối hội thoại mới nữa mà tự tìm kết nối đang rảnh có `lastUsed` cũ nhất (và không có file đang truyền dở) để đóng và nhường slot.
- **Chống chớp mất tin khi F5 ngay trong cửa sổ 500ms của RabbitMQ:** Tin vừa gửi (`SENT`) lẫn tin vừa nhận qua P2P đều được ghi vào store `inbox` của IndexedDB (`ChatLocalDatabase`). Khi user F5 trang ngay lập tức (trước khi RabbitMQ kịp xả mẻ 500ms xuống Postgres), UI gộp (`mergeChatMessages`) dữ liệu local `inbox`/`outbox` với lịch sử `GET /conversations/{id}/messages` theo bộ khóa `(conversationId, senderId, clientMessageId)` nên tin luôn hiển thị liền mạch, không bao giờ biến mất hay nhân đôi.

## Files to Create / Modify

- Modify: `frontend/src/types/chat.types.ts`
- Modify: `frontend/src/service/chat/chatProtocol.ts`
- Modify: `frontend/src/service/chat/peerProtocol.ts`
- Modify: `frontend/src/service/chat/PeerConnectionManager.ts`
- Modify: `frontend/src/service/chat/PeerRuntime.ts`
- Modify: `frontend/src/service/chat/RealtimeSession.ts`
- Modify: `frontend/src/service/chat/ChatLocalDatabase.ts`
- Create: `frontend/src/service/chat/ChatOutboxService.ts`
- Delete: `frontend/src/service/chat/ChatSyncService.ts`
- Modify: `frontend/src/api/chatSyncApi.ts`
- Modify: `frontend/src/stores/chatRuntimeStore.ts`
- Modify: `frontend/src/hooks/useChatSocket.ts`
- Modify: `frontend/src/components/chat/chatMessageStatus.ts`
- Modify: `frontend/src/components/chat/ChatRealtimeProvider.tsx`
- Modify: `frontend/src/components/chat/ChatWindow.tsx`
- Modify: `frontend/src/components/chat/ChatFiles.tsx`

## Tasks & Steps

1. **Dọn sạch WebSocket Chat & Receipt cũ ở Frontend:**
   - [x] Trong `RealtimeSession.ts`, xóa `sendText()`, bỏ subscribe `/user/queue/messages` và `/user/queue/receipts`, chỉ giữ kết nối STOMP và `peerBus.attach(client)`.
   - [x] Trong `ChatWindow.tsx`, xóa khối `IntersectionObserver` 60% mark-read; cập nhật `chatMessageStatus.ts` hiển thị rõ gọn: `QUEUED` (*"Đang chờ gửi..."*), `SENDING` (*"Đang đồng bộ..."*), `SENT` / `PERSISTED` (*"Đã gửi ✓"*), `FAILED` (*"Gửi lỗi"*).
   - [x] Trong `ChatLocalDatabase.ts`, bỏ thao tác ghi/đọc bảng `receipts`, thêm helper đánh dấu tin outbox đã `SENT` (chuyển từ `outbox` sang `inbox` local để giữ qua F5).
2. **Nâng cấp `PeerConnectionManager.ts` & `PeerRuntime.ts` (Outbound Queue + LRU):**
   - [x] Mở rộng frame DataChannel trong `peerProtocol.ts` cho phép gửi đầy đủ `{ version: 1, type: 'CHAT', kind: 'TEXT' | 'FILE', clientMessageId, conversationId, content, attachmentId, createdAt }`.
   - [x] Thêm `outboundQueues = new Map<string, PeerChatFrame[]>()` trong `PeerConnectionManager`: khi `sendChat` được gọi mà DataChannel chưa `open`, xếp vào queue và gọi `void this.open(conversationId)`; ngay khi DataChannel mở và verify xong thì xả FIFO toàn bộ queue của hội thoại đó.
   - [x] Cài đặt LRU eviction trong `PeerConnectionManager.open()`: khi `entries.size >= owner.maxPeerLinks`, tìm `Entry` có `lastUsed` nhỏ nhất (không đang truyền file P2P) và gọi `dispose(oldest, false)` trước khi mở link mới.
   - [x] Khi máy nhận B nhận được frame `CHAT` qua DataChannel: lưu ngay vào `ChatLocalDatabase.save(...)`, đẩy vào `chatRuntimeStore` để hiện tức thì trên UI, và tăng badge `unreadCount` nếu B đang không mở cửa sổ hội thoại đó.
3. **Xây dựng `ChatOutboxService.ts` (thay thế `ChatSyncService.ts`):**
   - [x] `sendText(conversationId, raw)` & `sendAttachment(conversationId, attachment)`:
     1. Validate độ dài ≤ 8 KiB, sinh `clientMessageId` cố định 1 lần duy nhất.
     2. Ghi vào IndexedDB `outbox` (`QUEUED`) và cập nhật `chatRuntimeStore` ngay để xóa ô nhập chữ mượt mà.
     3. Bắn ngay qua `peerRuntime.sendChat(...)` (đến thẳng trình duyệt đối phương qua Mesh P2P).
     4. Kích hoạt `flush()` gom tối đa **20 tin** từ `outbox` gọi `POST /api/v1/chat/messages/batch`.
   - [x] Khi `POST /messages/batch` trả về `acceptedClientMessageIds`: xóa các ID đó khỏi `outbox`, lưu bản `SENT` vào local `inbox`, cập nhật `chatRuntimeStore` sang `sendState: 'SENT'`.
   - [x] Khi offline hoặc gặp lỗi mạng / `503` (ví dụ RabbitMQ đang khởi động lại): giữ nguyên trong `outbox`, tự động retry theo backoff (`1s → 2s → 5s → 15s`) hoặc ngay khi trình duyệt phát sự kiện `window.addEventListener('online', ...)`.
   - [x] Giữ hàm `syncConversation(conversationId)` / `refreshInbox()` gọi `GET /api/v1/chat/inbox` & `catchUp` mỗi khi mở lại tab / reconnect mạng để lấy đủ các tin mà đối phương đã gửi trong lúc mình tắt máy offline.
4. **Cập nhật `useChatSocket.ts`, `ChatFiles.tsx` & `ChatRealtimeProvider.tsx`:**
   - [x] Trỏ toàn bộ thao tác gửi text và gửi file sang `chatOutboxService`; đảm bảo logout vẫn xóa sạch IndexedDB của tài khoản cũ qua `BroadcastChannel`.

## Pitfalls & Security Guards

- **Không sinh lại `clientMessageId` khi retry hoặc gửi qua 2 đường (P2P + HTTP Batch):** Cả gói P2P bay sang máy B lẫn gói HTTP bay vào RabbitMQ phải dùng **chung chính xác 1 `clientMessageId`** để lúc máy B tải lịch sử từ Postgres về, `mergeChatMessages` tự gộp làm một, không bao giờ hiện 2 bong bóng trùng nhau.
- **Validate chặt dữ liệu nhận từ P2P DataChannel:** Đối phương trên P2P không được tin tưởng tuyệt đối — luôn ép `senderId = entry.link.remoteAccountId` và `conversationId = entry.link.conversationId` đã được Backend ký trong `LinkView`, cấm frame P2P giả mạo `senderId` của người khác.

## Verification

- `cd frontend && npm run lint && npm run build`
