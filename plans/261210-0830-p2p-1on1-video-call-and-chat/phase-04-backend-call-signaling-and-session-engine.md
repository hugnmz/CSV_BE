---
phase: 4
title: "Phase 4: Backend Call Signaling Policy, Session Engine & Call History qua RabbitMQ"
status: todo
priority: P1
effort: "6h"
dependencies: [1, 2]
---

# Phase 4: Backend Call Signaling Policy, Session Engine & Call History qua RabbitMQ

## Goal

Xây dựng trọn bộ tầng báo hiệu & quản lý phiên gọi Video/Audio 1-1 phía Backend (`CallProtocol`, `CallSignalPolicy`, `CallSessionService`, `CallSignalingController`) và ghi thẻ lịch sử cuộc gọi (`CallHistoryRecorder`) đẩy thẳng vào hàng đợi RabbitMQ của Phase 2 (0 kết nối DB đồng bộ lúc cúp máy).

## Architecture & Key Decisions

- **Tách biệt hoàn toàn khỏi kênh báo hiệu của Chat DataChannel:** Mở rộng `ExactSessionSender` hỗ trợ hàng đợi `/queue/call-signals` tách khỏi `/queue/webrtc-signals`, kèm `broadcastToAccount` đẩy chuông tới mọi tab đang mở của người nhận.
- **`CallSignalPolicy` riêng cho Audio/Video:** Khác với `PeerSignalPolicy` (chỉ cho phép `m=application`), `CallSignalPolicy` chỉ whitelist `1 m=audio` (bắt buộc) và `0–1 m=video` (cấm `m=video` khi gọi `AUDIO`), xóa IP thật trong `o=`/`c=`, bắt buộc `a=fingerprint:`, và ép `typ relay` khi `!directAllowed`.
- **Early Offer + Chốt chặn chống lộ IP trước `ACCEPT`:**
  - Trong trạng thái `RINGING`, server cho phép chuyển tiếp Trickle ICE chiều `Caller → Callee` (để máy nhận nạp sẵn candidate ngay lúc đổ chuông), nhưng **từ chối mọi gói ICE chiều `Callee → Caller`** (`CALL_ICE_FORBIDDEN_BEFORE_ACCEPT`) cho tới khi `callee` gửi `ACCEPT`.
- **Xử lý Glare & Đa Tab:**
  - Nếu A và B cùng bấm gọi nhau trong cùng `conversationId`, gói `INVITE` chạm lock sau nhận `GLARE_LOSE(winningCallId)` thay vì `BUSY`.
  - Khi 1 tab bấm `ACCEPT`, các tab còn lại của người nhận nhận `ACCEPTED_ELSEWHERE(callId)` để tắt chuông ngay.
  - Theo phạm vi v1 đã chốt (chưa làm tự khôi phục khi rớt mạng), khi `SessionDisconnectEvent` nổ trên tab đang gọi, cuộc gọi kết thúc ngay với `ENDED(DISCONNECTED)`.
- **Lưu lịch sử cuộc gọi qua RabbitMQ (`CallHistoryRecorder`):** Khi cuộc gọi kết thúc (`COMPLETED`, `REJECTED`, `CANCELLED`, `TIMEOUT`, `BUSY`, `DISCONNECTED`), `CallHistoryRecorder` đóng gói một `ChatPersistEnvelope` với `kind = "CALL"`, `clientMessageId = callId` (idempotent 100%) và `metadata` JSON rồi đưa thẳng vào `ChatIngestService.enqueueInternal(...)` — tận dụng luôn 4 shard RabbitMQ gom batch xuống Postgres mà không mở bất kỳ DB transaction nào trên luồng WebSocket!

## Files to Create / Modify

- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/config/CallProperties.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/config/ChatPersistenceConfiguration.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ExactSessionSender.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ExactSessionSenderImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/peer/TurnCredentialService.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/call/CallProtocol.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/call/CallSignalPolicy.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/call/CallHistoryRecorder.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/call/CallSessionService.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/call/CallSignalingController.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/messaging/call/CallSignalPolicyTest.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/messaging/call/CallSessionServiceTest.java`

## Tasks & Steps

1. **Cấu hình `CallProperties`, `ExactSessionSender` & `TurnCredentialService`:**
   - [x] Tạo `CallProperties` (`app.chat.call`: `enabled = false`, `directDefault = true`, `ringingTimeout = 30s`, `maxDuration = 60m`, `maxConcurrentCalls = 2000`, `invitesPerMinute = 6`), đăng ký vào `ChatPersistenceConfiguration` và nối vào `ChatServiceImpl.capabilities()`.
   - [x] Mở rộng `ExactSessionSender` thêm `sendToQueue(accountId, stompSessionId, queueDestination, payload)` và `broadcastToAccount(accountId, queueDestination, payload)`.
   - [x] Thêm `TurnCredentialService.issueForCall(UUID accountId, boolean directAllowed)` cấp HMAC-SHA1 Coturn credentials cho cuộc gọi mà không ràng buộc vào `PeerLinkService`.
2. **Xây dựng `CallProtocol` & `CallSignalPolicy`:**
   - [x] Định nghĩa đầy đủ commands (`InviteCommand`, `AcceptCommand`, `IceCommand`, `MediaStateCommand`, `EndCommand`, `CallCredentialsRequest`) và events (`RINGING`, `INCOMING_CALL`, `ACCEPTED`, `ICE`, `MEDIA_STATE`, `ENDED`, `GLARE_LOSE`, `ACCEPTED_ELSEWHERE`, `ACK`, `ERROR`).
   - [x] Cài đặt `CallSignalPolicy` lọc SDP Audio/Video (≤ 64 KiB, cấm `\0`, bắt buộc `a=fingerprint:`, xóa IP `o=`/`c=`, lọc `a=remote-candidates:`, kiểm soát `typ relay` khi `!directAllowed`).
3. **Xây dựng `CallHistoryRecorder` (nối thẳng vào RabbitMQ `ChatIngestService`):**
   - [x] Sinh nội dung hiển thị tiếng Việt (`"Cuộc gọi video • 04:12"`, `"Cuộc gọi thoại nhỡ"`, `"Cuộc gọi bị từ chối"`, `"Cuộc gọi đã hủy"`) + chuỗi JSON `metadata` (`version`, `callId`, `mediaMode`, `outcome`, `durationSeconds`) và gọi `chatIngestService.enqueueInternal(...)` với `clientMessageId = callId`.
4. **Xây dựng `CallSessionService` & `CallSignalingController`:**
   - [x] Cài đặt máy trạng thái thread-safe (`invite`, `accept`, `ice`, `mediaState`, `end`, timeout 30s ringing, timeout `maxDuration`, và `@EventListener(SessionDisconnectEvent.class)`).
   - [x] Mở `POST /api/v1/calls/credentials` và `@MessageMapping` (`/call.invite`, `/call.accept`, `/call.ice`, `/call.media-state`, `/call.end`) trả về `/user/queue/call-signals` kèm `@MessageExceptionHandler` an toàn.
5. **Viết Unit Tests:**
   - [x] `CallSignalPolicyTest` & `CallSessionServiceTest` bao phủ: happy path, chặn ICE Callee trước `ACCEPT`, Glare `GLARE_LOSE`, Multi-tab `ACCEPTED_ELSEWHERE`, timeout 30s, disconnect teardown, và đẩy `CallHistoryRecorder` vào `ChatIngestService`.

## Pitfalls & Security Guards

- Không gọi `ConversationAccessCache` hay `ChatIngestService.enqueueInternal` bên trong khối `synchronized (monitor)` của `CallSessionService` để giữ lock nhẹ dưới vài micro-giây.
- Không log raw SDP/ICE trong mọi nhánh exception.

## Verification

- `cd backend && ./mvnw test -Dtest=CallSignalPolicyTest,CallSessionServiceTest`
- `cd backend && ./mvnw compile -B`
