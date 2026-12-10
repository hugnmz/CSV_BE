---
phase: 1
title: "Phase 1: Hạ tầng Dev (RabbitMQ + Coturn), Flyway Cutover & Dọn Sạch Code Cũ"
status: todo
priority: P1
effort: "4h"
dependencies: []
---

# Phase 1: Hạ tầng Dev (RabbitMQ + Coturn), Flyway Cutover & Dọn Sạch Code Cũ

## Goal

Chuẩn bị đầy đủ container `rabbitmq-dev` và `coturn-dev` cho môi trường phát triển, chốt Flyway cutover `V16` cho bảng `messages`, và xóa bỏ dứt điểm các nhánh gửi chat cũ (Legacy Redis Stream, DB Polling Outbox 500ms, STOMP `/chat.send`, và Read/Delivered Receipts) để chuẩn bị nền sạch cho kiến trúc mới.

## Architecture & Key Decisions

- **Một luồng lưu trữ duy nhất:** Không còn cờ `CHAT_DURABLE_ENABLED` chia đôi 2 writer cũ/mới. Migration `V16__enable_unified_chat_cutover.sql` bật cố định `chat_rollout.enabled = TRUE` (chỉ dùng `UPDATE`, không dùng `DROP`/`ALTER` nên vượt qua 100% Flyway Expand-and-Contract guard trên CI).
- **Xóa sạch Read Receipts & Polling Outbox ở tầng code:** Giữ nguyên các bảng cũ trong DB ở trạng thái không còn truy cập (tránh breaking migration), nhưng xóa toàn bộ class worker/service/DTO của Redis Stream cũ, `ChatOutboxWorker`, và `ReceiptService`, đồng thời bỏ `LEFT JOIN ChatReceiptState` / `ChatReadWatermark` khỏi các câu query lịch sử tin nhắn giúp đọc lịch sử nhanh hơn hẳn.
- **Đủ hạ tầng local trong 1 lệnh `docker compose`:** Bổ sung `rabbitmq-dev` (có Management UI `:15672` để quan sát 4 shard queues) và `coturn-dev` (`:3478` STUN/TURN) vào `docker-compose.dev.yml`.

## Files to Create / Modify

- Modify: `docker-compose.dev.yml`
- Create: `backend/src/main/resources/db/migration/V16__enable_unified_chat_cutover.sql`
- Modify: `backend/src/main/resources/application.yaml`
- Modify: `backend/src/main/resources/application-dev.yml`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/config/ChatProperties.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/config/ChatPersistenceStartupValidator.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/config/PeerStartupValidator.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/response/ChatCapabilitiesResponse.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/repository/projection/ChatMessageProjection.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/repository/ChatMessageQueryRepository.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/mapper/ChatMessageMapper.java`
- Modify: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/response/ChatMessageResponse.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/LegacyMessagePersistenceServiceImpl.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/worker/ChatStreamBatchWorker.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/LegacyChatImportService.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/LegacyChatImportServiceImpl.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/request/LegacyChatImportRequest.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/controller/ChatWebSocketController.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/worker/ChatOutboxWorker.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ChatEventDispatchService.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ChatEventDispatchServiceImpl.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ChatEventService.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ChatEventServiceImpl.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/ReceiptService.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/service/impl/ReceiptServiceImpl.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/request/ReceiptCommand.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/request/MarkReadRequest.java`
- Delete: `backend/src/main/java/com/chosinhvien/backend/messaging/dto/response/ReceiptSnapshot.java`

## Tasks & Steps

1. **Cập nhật `docker-compose.dev.yml` & cấu hình RabbitMQ/Coturn:**
   - [x] Thêm `rabbitmq-dev` (`rabbitmq:3.13-management-alpine`, cổng `5672:5672`, `15672:15672`, volume `rabbitmq_dev_data`, healthcheck `rabbitmq-diagnostics -q ping`).
   - [x] Thêm `coturn-dev` (`coturn/coturn:4.6.2-alpine`, cổng `3478:3478/udp`, `3478:3478/tcp`, `49160-49200:49160-49200/udp`, `--fingerprint --lt-cred-mech --use-auth-secret --static-auth-secret=${CHAT_TURN_SHARED_SECRET:-dev-coturn-shared-secret-at-least-32-chars} --realm=chosinhvien.local --min-port=49160 --max-port=49200 --no-cli`).
   - [x] Cập nhật `application-dev.yml` và `application.yaml`: cấu hình `spring.rabbitmq` (`host`, `port`, `username`, `password`, `publisher-confirm-type: correlated`, `publisher-returns: true`), bật healthcheck RabbitMQ khi chat/media hoạt động, và thêm `app.chat.rabbit.*` (`shards: 4`, `batch-size: 100`, `batch-timeout-ms: 500`) + `app.chat.call.*`.
2. **Thêm Flyway `V16__enable_unified_chat_cutover.sql`:**
   - [x] Viết `UPDATE chat_rollout SET enabled = TRUE WHERE id = TRUE;` để kích hoạt chính thức hàng rào `client_message_id IS NOT NULL` trên mọi môi trường mà không cần chạy tay script phụ.
   - [x] Cập nhật `ChatPersistenceStartupValidator` và `PeerStartupValidator` bỏ phụ thuộc vào cờ `app.chat.durable-enabled` cũ.
3. **Xóa sạch các class gửi chat cũ, polling outbox & read receipts:**
   - [x] Xóa nhóm Legacy Redis Stream (`LegacyMessagePersistenceServiceImpl`, `ChatStreamBatchWorker`, `LegacyChatImportService*`, `LegacyChatImportRequest`, `ChatWebSocketController`) và dọn các test cũ gắn với các class đã xóa.
   - [x] Xóa nhóm Outbox Polling & Receipts (`ChatOutboxWorker`, `ChatEventDispatchService*`, `ChatEventService*`, `ReceiptService*`, `ReceiptCommand`, `MarkReadRequest`, `ReceiptSnapshot`) và bỏ scheduler `chatOutboxScheduler` trong `ChatPersistenceConfiguration`.
4. **Rút gọn Query Lịch sử & DTO Message:**
   - [x] Trong `ChatMessageQueryRepository`, bỏ 2 phép `LEFT JOIN ChatReceiptState` và `LEFT JOIN ChatReadWatermark`; lấy trực tiếp `m.metadata` vào `ChatMessageProjection`.
   - [x] Cập nhật `ChatMessageMapper` và `ChatMessageResponse` (thêm trường `String metadata`, bỏ tính toán `effectiveReadAt`/`receiptStatus`, trả cố định `persistence = "persisted"` cho tin đọc từ PostgreSQL).
   - [x] Cập nhật `ChatCapabilitiesResponse` thành `(int protocolVersion, boolean durable, boolean peer, boolean attachments, boolean call)` với `durable = true` mặc định để tương thích ngược sạch sẽ.

## Pitfalls & Security Guards

- Kiểm tra kỹ `ChatAttachmentProcessor` / `ChatAttachmentStateService` trước khi xóa `ChatEventService`: nếu pipeline đính kèm file cũ có gọi `ChatEventService`, thay điểm gọi đó sang service thông báo nhẹ hoặc `ChatIngestService` ở Phase 2 để không gãy compile.
- Tuyệt đối không dùng lệnh `DROP TABLE` trong `V16` để không vi phạm CI Flyway Expand-and-Contract check.

## Verification

- `docker compose -f docker-compose.dev.yml config` (kiểm tra cú pháp YAML hợp lệ)
- *(Sau khi nối `ChatIngestService` ở Phase 2)*: `cd backend && ./mvnw compile -B`
