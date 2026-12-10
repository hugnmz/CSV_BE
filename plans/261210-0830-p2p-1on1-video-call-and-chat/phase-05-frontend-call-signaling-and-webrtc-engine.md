---
phase: 5
title: "Phase 5: Frontend CallBus, WebRTC CallManager Engine & Âm Báo"
status: todo
priority: P1
effort: "5h"
dependencies: [3, 4]
---

# Phase 5: Frontend CallBus, WebRTC CallManager Engine & Âm Báo

## Goal

Xây dựng tầng signaling riêng cho Call (`CallBus`), store trạng thái cuộc gọi (`callStore`), âm báo Web Audio (`CallSoundEffects`), và engine WebRTC độc lập (`CallManager`) hỗ trợ **Early Offer + song song gom ICE 2 đầu + khóa gửi ICE Callee trước Accept**.

## Architecture & Key Decisions

- **Độc lập hoàn toàn với `PeerBus` và `PeerConnectionManager`:** `CallBus` đăng ký `/user/queue/call-signals` trên kết nối STOMP dùng chung của `RealtimeSession`. Khi cúp máy, `CallManager` đóng `RTCPeerConnection` của cuộc gọi mà không làm đứt kênh `RTCDataChannel` đang chat 1-1 P2P.
- **Tối ưu tốc độ lên hình (< 0.5s sau khi bấm Nghe):**
  - *Caller:* `Promise.all([getUserMedia, callApi.issueCredentials])` + khởi tạo ngay `RTCPeerConnection({ iceServers, iceTransportPolicy, iceCandidatePoolSize: 4, bundlePolicy: 'max-bundle' })`, giới hạn video `maxBitrate = 1_200_000` bps, tạo Offer và bắn Trickle ICE ngay từ giây thứ 0.
  - *Callee khi nhận `INCOMING_CALL`:* Khởi tạo sẵn `RTCPeerConnection` với `iceCandidatePoolSize: 4` + `setRemoteDescription(offer)` + nạp sẵn ICE của Caller; mọi ICE local gom được giữ trong `pendingLocalIce[]` ở RAM, chỉ gửi qua WS sau khi người dùng bấm `acceptCall()`.
- **Đồng bộ thẻ lịch sử cuộc gọi tức thì trên UI:** Vì không còn dùng WebSocket đẩy tin nhắn chat từ server, ngay khi nhận sự kiện `ENDED` từ `CallBus` (có kèm summary payload `callId`, `content`, `metadata`, `createdAt`), `CallManager` ghi luôn thẻ `kind = "CALL"` (`clientMessageId = callId`) vào `ChatLocalDatabase` (`inbox`) + `chatRuntimeStore` để cả 2 bên thấy ngay dòng tóm tắt cuộc gọi trong khung chat mà không cần đợi F5 (lúc F5 sẽ khớp tự động với bản ghi RabbitMQ đã batch xuống Postgres!).

## Files to Create / Modify

- Create: `frontend/src/service/chat/callProtocol.ts`
- Create: `frontend/src/service/chat/CallBus.ts`
- Modify: `frontend/src/service/chat/RealtimeSession.ts`
- Create: `frontend/src/stores/callStore.ts`
- Create: `frontend/src/service/chat/CallSoundEffects.ts`
- Create: `frontend/src/service/chat/CallManager.ts`
- Modify: `frontend/src/components/chat/ChatRealtimeProvider.tsx`

## Tasks & Steps

1. **Tạo `callProtocol.ts` & `CallBus.ts`:**
   - [x] Định nghĩa kiểu dữ liệu & hàm validate (`parseCallEvent`, `parseCallMetadata`) khớp với `CallProtocol.java` (bao gồm `summary` trong `EndedPayload` để UI cập nhật tức thì thẻ lịch sử cuộc gọi).
   - [x] Viết `callApi.issueCredentials(conversationId, relayOnly, signal)` gọi `POST /api/v1/calls/credentials`.
   - [x] Cài đặt `CallBus.ts` subscribe `/user/queue/call-signals`, hỗ trợ `request(command, payload)` theo `requestId` (timeout 5s) và nối `callBus.attach(client)` / `callBus.detach(client)` vào `RealtimeSession.ts`.
2. **Tạo `callStore.ts` & `CallSoundEffects.ts`:**
   - [x] Tạo Zustand store `callStore.ts` quản lý `enabled`, `phase` (`IDLE | OUTGOING | INCOMING | CONNECTING | CONNECTED | ENDED`), `callId`, `conversationId`, `partnerId`, `partnerName`, `mediaMode`, `isCaller`, `relayOnly`, `directAllowed`, `transportType`, `localStream`, `remoteStream`, `localAudioEnabled`, `localVideoEnabled`, `remoteAudioEnabled`, `remoteVideoEnabled`, `connectedAt`, `endReason`, `error`, `isMinimized`, `isInCallChatOpen`.
   - [x] Tạo `CallSoundEffects.ts` dùng Web Audio API tổng hợp `playRingback()`, `playRingtone()`, `playConnectedChime()` (tránh mất tiếng *"Alo"* đầu tiên), `playHangupTone()`, `stopAll()`.
3. **Xây dựng `CallManager.ts` & gắn lifecycle:**
   - [x] `startCall(conversation, mediaMode, options)` + xử lý `GLARE_LOSE` (đóng `pc` thua cuộc, tái sử dụng `localStream` nếu mode tương thích).
   - [x] Xử lý `INCOMING_CALL` (pre-warm `pc` với `iceCandidatePoolSize: 4`, `setRemoteDescription`, giữ kín `pendingLocalIce[]`) + `acceptCall()` (xin `getUserMedia`, gắn track, `createAnswer()`, xả `pendingLocalIce[]`).
   - [x] Xử lý `ACCEPTED_ELSEWHERE`, `MEDIA_STATE`, `ENDED` (ghi thẻ `CALL` vào `chatRuntimeStore` + `ChatLocalDatabase`), đọc `pc.getStats()` lấy `transportType` (`direct` vs `relay`), và dọn dẹp phần cứng `track.stop()` + `pc.close()` ở mọi nhánh thoát (kể cả logout trong `ChatRealtimeProvider.tsx` và `pagehide`).

## Pitfalls & Security Guards

- Khi `getUserMedia` đang chờ user bấm *Cho phép* mà đầu bên kia bấm Hủy (`CANCEL`) trước: ngay khi `getUserMedia` resolve muộn, kiểm tra `this.currentCallId !== callId` để gọi `stream.getTracks().forEach(t => t.stop())` ngay lập tức, không để đèn xanh webcam sáng treo.

## Verification

- `cd frontend && npm run lint && npm run build`
