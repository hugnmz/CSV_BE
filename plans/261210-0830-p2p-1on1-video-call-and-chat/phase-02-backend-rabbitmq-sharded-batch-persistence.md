---
phase: 2
title: "Phase 2: Backend RabbitMQ Sharded Quorum Queues & Micro-Batch DB Persistence"
status: todo
priority: P1
effort: "6h"
dependencies: [1]
---

# Phase 2: Backend RabbitMQ Sharded Quorum Queues & Micro-Batch DB Persistence

## Goal

Xây dựng pipeline tiếp nhận tin nhắn tốc độ cao không chạm DB trên luồng HTTP (`ChatIngestService` → 4 Sharded RabbitMQ Quorum Queues) và worker gom lô (`ChatPersistBatchWorker` ghi tối đa 100 tin hoặc mỗi 500ms trong đúng 1 JDBC Batch Transaction xuống PostgreSQL), đồng thời mở mặc định kết nối P2P trực tiếp + nâng giới hạn kết nối cho `PeerLinkService`.

## Architecture & Key Decisions

- **4 Sharded Quorum Queues xử lý hàng vạn hội thoại song song không sai thứ tự:**
  - Exchange `chat.persist.exchange` (`DirectExchange`) định tuyến tới 4 Quorum Queues cố định `chat.persist.q0` .. `chat.persist.q3` theo công thức `shard = Math.floorMod(conversationId.hashCode(), 4)`.
  - Mỗi queue bật `x-single-active-consumer: true` và `x-delivery-limit: 5` (quá 5 lần lỗi chuyển sang `chat.persist.dead` DLQ). Mọi tin nhắn của cùng 1 `conversationId` luôn đi vào đúng 1 queue FIFO và chỉ do 1 consumer duy nhất cấp `sequenceNumber` → 100% không bao giờ nhảy cóc hay đảo thứ tự, dù có 20 hay 200.000 hội thoại đan xen.
- **0 DB Hit trên luồng nhận tin (`ChatIngestService`):**
  - Cache cặp thành viên `(conversationId -> buyerId, sellerId)` trong `ConversationAccessCache` (TTL 10 phút).
  - HTTP `POST /api/v1/chat/messages/batch` (và `/messages` lẻ) kiểm tra JWT + cache quyền + validate kích thước (≤ 8 KiB), bắn message persistent vào RabbitMQ, chờ **Publisher Confirm** (tối đa 3s), rồi trả ngay `{ acceptedClientMessageIds, status: "SENT" }` mà không mở kết nối PostgreSQL.
- **1 JDBC Batch Transaction cho cả trăm tin (`ChatBatchPersistenceService`):**
  - `SimpleRabbitListenerContainerFactory` bật `batchListener = true`, `consumerBatchEnabled = true`, `batchSize = 100`, `receiveTimeout = 500ms`, `AcknowledgeMode.MANUAL`.
  - Khi nhận 1 lô `List<Message>`:
    1. Gộp trùng `(conversationId, senderId, clientMessageId)` ngay trên RAM.
    2. Sắp xếp các `conversationId` theo thứ tự UUID tăng dần (chống deadlock tuyệt đối khi khóa nhiều hội thoại).
    3. Chạy 1 câu truy vấn kiểm tra các `client_message_id` đã tồn tại trong DB (phòng trường hợp redelivery sau crash) để loại ra trước khi cấp `sequenceNumber`, không làm hụt hay nhảy số sequence.
    4. Khóa & cộng dồn `chat_counters` đúng 1 lần cho mỗi `conversationId` có tin mới (`last_sequence + newCount`).
    5. Thực thi `JdbcTemplate.batchUpdate` chèn toàn bộ tin mới vào `messages` (`ON CONFLICT (conversation_id, sender_id, client_message_id) DO NOTHING`) và batch `UPDATE conversations SET updated_at = ...` trong **1 transaction duy nhất**.
    6. Sau khi DB commit xong mới gọi `channel.basicAck(lastDeliveryTag, true)`.
- **Mặc định nối thẳng P2P cho Chat (`PeerLinkService`):** Khởi tạo consent mặc định theo `peerProperties.isDirectEnabled()` và nâng `maxPeerLinksPerSession` mặc định từ `4` lên `8` để phục vụ cơ chế xoay vòng LRU ở Frontend.

## Files to Create / Modify

- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/rabbit/ChatRabbitProperties.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/rabbit/ChatRabbitConfiguration.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/rabbit/ChatPersistEnvelope.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ConversationAccessCache.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/request/ChatBatchSendRequest.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/response/ChatIngestResponse.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ChatIngestService.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ChatIngestServiceImpl.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ChatBatchPersistenceService.java`
- Create: `backend/src/main/java/com/chosinhvien/backend/messaging/worker/ChatPersistBatchWorker.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/controller/ChatCommandController.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ChatService.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ChatServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ChatSyncServiceImpl.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/MessagePersistenceService.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/MessagePersistenceServiceImpl.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/config/PeerProperties.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/peer/PeerLinkService.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/messaging/service/ChatBatchPersistenceServiceTest.java`
- Create: `backend/src/test/java/com/chosinhvien/backend/messaging/service/ChatIngestServiceTest.java`

## Tasks & Steps

1. **Khai báo Topology RabbitMQ (`ChatRabbitConfiguration.java`):**
   - [x] Tạo `ChatRabbitProperties` (`app.chat.rabbit`: `shards = 4`, `batchSize = 100`, `batchTimeoutMs = 500`, `confirmTimeoutMs = 3000`).
   - [x] Tạo `DirectExchange("chat.persist.exchange")`, 4 Quorum Queues `chat.persist.q0..q3` (`quorum()`, `singleActiveConsumer()`, `deliveryLimit(5)`, `deadLetterExchange`, `deadLetterRoutingKey("chat.persist.dead")`, `maxLength(50_000)`), và `chat.persist.dead` (Quorum DLQ).
   - [x] Khai báo `chatRabbitTemplate` (JSON/byte serializer, `mandatory = true`, correlated publisher confirms) và `chatBatchListenerFactory` (`batchListener = true`, `consumerBatchEnabled = true`, `batchSize = 100`, `receiveTimeout = 500L`, `AcknowledgeMode.MANUAL`, `prefetchCount = 100`).
2. **Xây dựng `ConversationAccessCache` & `ChatIngestService`:**
   - [x] `ConversationAccessCache`: cache bounded (tối đa 10.000 entries, TTL 10 phút) ánh xạ `conversationId -> Pair(buyerId, sellerId)` (miss lần đầu mới đọc `ConversationRepository`).
   - [x] `ChatIngestService`: nhận 1 tin hoặc batch `1..20` tin (`ChatBatchSendRequest`), kiểm tra sender từ `UserPrincipal`, chuẩn hóa nội dung qua `ChatMessageValidator`, kiểm tra attachment (nếu có `attachmentId`), gán `messageId = UUID.randomUUID()` + `acceptedAt = Instant.now()`, publish tới shard tương ứng kèm `CorrelationData`, đợi broker ACK trong 3s và trả `ChatIngestResponse(acceptedClientMessageIds, "SENT", acceptedAt)`.
   - [x] Mở thêm hàm nội bộ `enqueueInternal(ChatPersistEnvelope envelope)` để Phase 4 (`CallHistoryRecorder`) đẩy thẻ lịch sử cuộc gọi vào cùng luồng RabbitMQ mà không cần mở kết nối DB riêng.
3. **Cập nhật `ChatCommandController` & `ChatService`:**
   - [x] Thêm `POST /api/v1/chat/messages/batch` (và chuyển `POST /api/v1/chat/messages` sang dùng `ChatIngestService`), xóa hẳn `/receipts`, `/snapshots` và xóa `MessagePersistenceServiceImpl` cũ.
   - [x] Rút gọn `ChatSyncServiceImpl` (chỉ giữ `catchUp` đọc tin mới theo `afterSequence` và `inbox` danh sách hội thoại gần đây khi user online lại sau thời gian tắt máy).
4. **Xây dựng `ChatBatchPersistenceService` & `ChatPersistBatchWorker`:**
   - [x] Lắng nghe `chat.persist.q0..q3` theo batch; parse danh sách `ChatPersistEnvelope`.
   - [x] Trong 1 `@Transactional`: lọc trùng trong batch + lọc trùng DB theo `client_message_id`, khóa/cập nhật `chat_counters` theo thứ tự `conversationId` đã sort, cấp dải `sequence_number` liên tục, chạy `JdbcTemplate.batchUpdate` vào `messages` (kèm `kind`, `metadata::jsonb`, `attachment_id`) và cập nhật `conversations.updated_at`.
   - [x] Sau khi transaction commit thành công, gọi `channel.basicAck(lastDeliveryTag, true)`; nếu lỗi DB tạm thời gọi `channel.basicNack(lastDeliveryTag, true, true)`.
5. **Tối ưu P2P Chat mặc định trong `PeerLinkService`:**
   - [x] Đổi `maxPeerLinksPerSession` mặc định trong `PeerProperties` lên `8`.
   - [x] Trong constructor `PeerLinkService.Link`, khởi tạo `firstConsent = properties.isDirectEnabled()` và `secondConsent = properties.isDirectEnabled()` để 2 trình duyệt tự động nối thẳng P2P ngay khi mở chat (vẫn cho phép user bỏ chọn trong `PeerControls` để thu hồi về Relay ẩn IP bất cứ lúc nào).
6. **Viết Unit Tests:**
   - [x] `ChatIngestServiceTest`: kiểm tra định tuyến đúng shard `0..3` cho cùng `conversationId`, từ chối user không thuộc hội thoại, trả lỗi retryable `503` khi broker NACK/timeout.
   - [x] `ChatBatchPersistenceServiceTest`: kiểm tra 1 batch trộn 3 `conversationId` khác nhau + chứa tin gửi trùng `clientMessageId` vẫn cấp `sequenceNumber` liên tục không đứt quãng và thực thi đúng 1 batch insert.

## Pitfalls & Security Guards

- **Không bao giờ ACK RabbitMQ bên trong `@Transactional` trước khi commit:** `ChatPersistBatchWorker` (không gắn `@Transactional`) gọi `batchPersistenceService.persistBatch(envelopes)` (có `@Transactional`); chỉ khi hàm đó return xong (nghĩa là Spring đã commit xuống Postgres) mới gọi `channel.basicAck(...)`.
- **Kiểu cột `metadata` là `jsonb` trong Postgres:** Trong câu SQL `JdbcTemplate.batchUpdate`, ép kiểu `CAST(? AS jsonb)` rõ ràng để JDBC driver PostgreSQL không báo lỗi type mismatch `character varying vs jsonb`.

## Verification

- `cd backend && ./mvnw test -Dtest=ChatIngestServiceTest,ChatBatchPersistenceServiceTest`
- `cd backend && ./mvnw compile -B`
