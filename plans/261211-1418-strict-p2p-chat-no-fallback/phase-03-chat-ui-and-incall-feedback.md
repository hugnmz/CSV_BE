---
phase: 3
title: "Phase 3: Cập nhật UI Chat 1-1, In-Call Chat & PeerControls"
status: pending
priority: P1
effort: "2h"
dependencies: [1, 2]
---

# Phase 3: Cập nhật UI Chat 1-1, In-Call Chat & PeerControls

## Goal
Đồng bộ trải nghiệm người dùng trên `ChatWindow`, `VideoCallModal` (In-Call Chat) và `PeerControls` theo đúng chế độ Strict P2P: khóa/cảnh báo rõ khi P2P lỗi mạng hoặc chưa kết nối, loại bỏ copywriting hứa hẹn gửi offline, và cho phép bấm thử kết nối lại P2P.

## Files to Create / Modify
- Modify: `frontend/src/hooks/useChatSocket.ts`
- Modify: `frontend/src/components/chat/ChatWindow.tsx`
- Modify: `frontend/src/components/chat/VideoCallModal.tsx`
- Modify: `frontend/src/components/chat/PeerControls.tsx`

## Requirements
- [ ] `ChatWindow.tsx` và `VideoCallModal.tsx` (`InCallChatPanel`) biết chính xác trạng thái P2P của `conversationId` hiện tại (`CONNECTED`, `SIGNALING`/`CONNECTING`, `FAILED`/chưa có link).
- [ ] Khi P2P chưa `CONNECTED`:
  - Nút gửi bị disable (`disabled={!isPeerReady || !inputText.trim() || submitting}`) và ô nhập hiển thị placeholder rõ ràng (ví dụ: *"Đang kết nối P2P…"* hoặc *"Mất kết nối P2P — không thể gửi tin nhắn"*).
  - Xóa hoàn toàn placeholder cũ *"Đang offline · Tin sẽ tự gửi khi có mạng…"*.
  - Map đủ lỗi `P2P_UNAVAILABLE` và `P2P_SEND_FAILED` trong bảng thông báo lỗi gửi tin của cả `ChatWindow` và `InCallChatPanel`.
- [ ] `PeerControls.tsx`:
  - Hiển thị rõ trạng thái lỗi (`entry?.state === 'FAILED'` hoặc `!isSignalingReady`): *"Mất kết nối P2P — không thể nhắn tin"* (màu đỏ/rose).
  - Bổ sung nút **"Kết nối lại"** gọi `peerRuntime.retryConversation(conversationId)` khi trạng thái là `FAILED` hoặc chưa có link.
  - Sửa câu trạng thái follower tab (bỏ câu *"tin vẫn được lưu IndexedDB"* gây hiểu nhầm có fallback, đổi thành *"Tab khác đang giữ kết nối P2P; hãy nhắn trên tab đó"*).

## Implementation Steps
1. **Cập nhật `frontend/src/hooks/useChatSocket.ts`:**
   - Có thể export thêm selector/hook nhỏ `useConversationPeerReady(conversationId)` đọc `usePeerStore` (`owner && signaling === 'READY' && link?.state === 'CONNECTED'`) để `ChatWindow` và `VideoCallModal` dùng chung, tránh lặp logic.
2. **Cập nhật `frontend/src/components/chat/ChatWindow.tsx`:**
   - Dùng `useConversationPeerReady(conversationId)` để điều khiển `disabled` của nút gửi, nút gửi file (`ChatFileButton`), và placeholder ô input.
   - Bổ sung 2 thông báo lỗi trong `handleSend`:
     - `P2P_UNAVAILABLE`: `'Chưa có kết nối P2P với đối phương. Không thể gửi tin nhắn.'`
     - `P2P_SEND_FAILED`: `'Kết nối P2P bị gián đoạn khi đang gửi. Vui lòng kết nối lại.'`
3. **Cập nhật `frontend/src/components/chat/VideoCallModal.tsx`:**
   - Trong `InCallChatPanel`, áp dụng cùng kiểm tra `isPeerReady`, hiển thị lỗi `sendError` nếu `sendText` trả `ok: false`, và disable nút gửi khi P2P chat chưa `CONNECTED`.
4. **Cập nhật `frontend/src/components/chat/PeerControls.tsx`:**
   - Thêm nhánh hiển thị trạng thái `FAILED` (và khi `signaling === 'OFFLINE'`) kèm nút **"Thử kết nối lại"** gọi `peerRuntime.retryConversation(conversationId)`.
   - Cập nhật text trạng thái khi `!owner` để phản ánh đúng Strict P2P.

## Todo
- [ ] Thêm helper `useConversationPeerReady(conversationId)` trong `useChatSocket.ts`
- [ ] Cập nhật `ChatWindow.tsx` (disable khi chưa có P2P, cập nhật placeholder & map lỗi `P2P_UNAVAILABLE`/`P2P_SEND_FAILED`)
- [ ] Cập nhật `InCallChatPanel` trong `VideoCallModal.tsx` theo cùng quy tắc Strict P2P
- [ ] Cập nhật `PeerControls.tsx` hiển thị trạng thái lỗi P2P & nút "Thử kết nối lại"

## Verification
- `cd frontend && npm run lint && npm run build`

## Success Criteria
- Người dùng nhìn thấy ngay trạng thái P2P (`Đang kết nối P2P…`, `Mesh P2P Trực tiếp` / `WebRTC Relay`, hoặc `Mất kết nối P2P — không thể nhắn tin`).
- Không còn UI nào cho phép gửi tin nhắn hoặc hiển thị thông điệp *"Tin sẽ tự gửi khi có mạng"* khi P2P lỗi.
