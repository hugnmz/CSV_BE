---
phase: 1
title: "Phase 1: Cứng hóa tầng WebRTC P2P Transport Gate"
status: pending
priority: P1
effort: "2h"
dependencies: []
---

# Phase 1: Cứng hóa tầng WebRTC P2P Transport Gate

## Goal
Biến `PeerConnectionManager`, `PeerRuntime` và `peerStore` thành cổng kiểm soát P2P nghiêm ngặt: bỏ hoàn toàn trạng thái `FALLBACK` và hàng đợi `outboundQueues`, trả về kết quả gửi đồng bộ và cung cấp API kiểm tra/kết nối lại P2P theo từng `conversationId`.

## Files to Create / Modify
- Modify: `frontend/src/stores/peerStore.ts`
- Modify: `frontend/src/service/chat/PeerConnectionManager.ts`
- Modify: `frontend/src/service/chat/PeerRuntime.ts`

## Requirements
- [ ] `PeerLinkState.state` không còn giá trị `'FALLBACK'`; thay bằng `'SIGNALING' | 'CONNECTING' | 'CONNECTED' | 'FAILED'` (kèm `error?: string | null` nếu cần hiển thị nguyên nhân lỗi mạng/timeout).
- [ ] `PeerConnectionManager` bỏ hoàn toàn `outboundQueues`, `enqueueOutbound()`, `flushOutboundQueue()` — không âm thầm giữ tin khi DataChannel chưa `open` & `verified`.
- [ ] `PeerConnectionManager.sendChat()` trả về `{ ok: true } | { ok: false; code: 'P2P_UNAVAILABLE' | 'P2P_SEND_FAILED' }` thay vì `void`.
- [ ] `PeerRuntime` cung cấp `isConversationReady(conversationId: string): boolean`, `retryConversation(conversationId: string): void`, và `sendChat(...)` chuyển tiếp đúng kết quả từ `PeerConnectionManager` (nếu `!this.isOwner()` hoặc `!this.manager` thì trả `{ ok: false, code: 'P2P_UNAVAILABLE' }`).

## Implementation Steps
1. **Cập nhật `frontend/src/stores/peerStore.ts`:**
   - Đổi union `PeerLinkState['state']` từ `'SIGNALING' | 'CONNECTING' | 'CONNECTED' | 'FALLBACK'` sang `'SIGNALING' | 'CONNECTING' | 'CONNECTED' | 'FAILED'`.
   - Thêm trường tùy chọn `reason?: string` trong `PeerLinkState` để phân biệt lỗi mạng (`ICE_FAILED`), timeout (`HANDSHAKE_TIMEOUT`), hoặc bị ngắt (`DISCONNECTED`).
2. **Cập nhật `frontend/src/service/chat/PeerConnectionManager.ts`:**
   - Xóa `outboundQueues`, `enqueueOutbound()`, `flushOutboundQueue()`, và bỏ lời gọi `flushOutboundQueue()` trong `bindChannel` / `verifyTransport`.
   - Sửa `sendChat(payload, createdAt)`:
     - Tìm `entry` của `payload.conversationId`.
     - Nếu `!this.active() || this.closed || !entry || !this.canTransmit(entry)`: trả `{ ok: false, code: 'P2P_UNAVAILABLE' }` (không gọi `open()` ngầm để đệm tin).
     - Gọi `this.transmitFrame(entry, { payload, createdAt })`: nếu `true` trả `{ ok: true }`, nếu `false` trả `{ ok: false, code: 'P2P_SEND_FAILED' }`.
   - Thêm `isReady(conversationId: string): boolean` kiểm tra tồn tại `entry` thỏa `this.canTransmit(entry)`.
   - Thêm `retry(conversationId: string): void` xóa backoff `attempts` cho `conversationId` và gọi `void this.open(conversationId)`.
   - Trong `dispose(entry, notify)`: khi bị ngắt do lỗi mạng (`pc.connectionState === 'failed'`, timeout 15s chưa `verified`, `channel.onerror`, hoặc revoked), cập nhật trạng thái trong `peerStore` sang `'FAILED'` với `reason` tương ứng thay vì `'FALLBACK'` (khi chủ động close/LRU eviction mới xóa khỏi `links`).
3. **Cập nhật `frontend/src/service/chat/PeerRuntime.ts`:**
   - Đổi `sendChat(...)` trả `{ ok: true } | { ok: false; code: 'P2P_UNAVAILABLE' | 'P2P_SEND_FAILED' }` (xóa alias `preview` nếu không còn dùng).
   - Thêm `isConversationReady(conversationId: string): boolean` và `retryConversation(conversationId: string): void`.
   - Trong `canFlush`: giữ nguyên quyền flush cho tab owner để persist những tin đã gửi P2P thành công.

## Todo
- [ ] Xóa trạng thái `'FALLBACK'` khỏi `peerStore.ts`, thay bằng `'FAILED'` + `reason`
- [ ] Xóa `outboundQueues` và đổi `PeerConnectionManager.sendChat()` trả kết quả đồng bộ
- [ ] Thêm `isReady()` / `retry()` trong `PeerConnectionManager.ts` và expose qua `PeerRuntime.ts`
- [ ] Cập nhật `dispose()` ghi nhận trạng thái `'FAILED'` khi P2P lỗi mạng/timeout

## Verification
- `cd frontend && npm run lint && npm run build`
- `grep -rn "FALLBACK" frontend/src/stores/peerStore.ts frontend/src/service/chat/PeerConnectionManager.ts` trả về 0 dòng khớp.

## Success Criteria
- Không còn bất kỳ trạng thái `FALLBACK` hay hàng đợi đệm tin `outboundQueues` trong tầng WebRTC P2P.
- Gọi `peerRuntime.sendChat()` khi kênh P2P chưa `CONNECTED` luôn trả `{ ok: false, code: 'P2P_UNAVAILABLE' }` ngay lập tức.
