---
title: "Phase 1: Monorepo & App Production Readiness"
status: todo
---

# Phase 1: Monorepo & App Production Readiness

## Overview

Gộp toàn bộ mã nguồn về 1 GitHub Monorepo duy nhất và xử lý 3 điểm kỹ thuật thực tế phát hiện trong codebase để FE (Cloudflare Pages) và BE (EC2 + AWS S3 + Media Pipeline) hoạt động trơn tru trên môi trường production.

## Requirements

- [ ] Thư mục gốc trở thành 1 Git Monorepo thống nhất (`backend/`, `frontend/`, `deploy/`, `.github/`), không còn nested `.git` bên trong `backend/` gây lỗi submodule khi push.
- [ ] Frontend kết nối được WebSocket STOMP sang `wss://api.hungnm.id.vn/ws` khi FE chạy ở `https://chosinhvien.hungnm.id.vn` (không còn hardcode `window.location.origin` trong `RealtimeSession.ts`).
- [ ] Docker image Backend có sẵn `ffmpeg` cho xử lý video trong Media Pipeline và cấu hình `application-prod.yml` hỗ trợ AWS S3 (`ap-southeast-1`), RabbitMQ, Elasticsearch, ClamAV và Coturn qua biến môi trường.

## Files to Create / Modify

- Modify: `frontend/src/service/chat/RealtimeSession.ts` (đọc `VITE_WS_URL` hoặc suy ra origin từ `VITE_API_BASE_URL`, fallback về `window.location.origin` cho dev/local).
- Create: `frontend/public/_redirects` (`/* /index.html 200` đảm bảo SPA routing trên Cloudflare Pages).
- Modify: `backend/Dockerfile` (cài thêm `ffmpeg` trong stage runtime; giữ chạy bằng non-root user `spring`).
- Modify: `backend/src/main/java/com/chosinhvien/backend/common/config/MinioConfig.java` (thêm cờ `minio.region` và `minio.auto-create-bucket: true` mặc định, tắt `false` ở prod để không gọi `makeBucket`/`setBucketPolicy` lên AWS S3 đã cấu hình sẵn).
- Modify: `backend/src/main/resources/application-prod.yml` (bổ sung cấu hình `spring.elasticsearch.uris`, `spring.rabbitmq.*`, `minio.region`, `minio.auto-create-bucket: false`, `app.chat.peer.*`, `app.media.*`, `management.endpoint.health.show-details: never` đọc từ env vars).
- Modify: `.gitignore` (đảm bảo loại trừ tuyệt đối `.env*`, `*.pem`, `*.secret`, `ops/chat-lab/lab.env`, `plans/*.db` nếu có).

## Implementation Steps

1. **Sửa WebSocket URL phía Frontend (`RealtimeSession.ts`):**
   - Tại dòng 73 của `frontend/src/service/chat/RealtimeSession.ts`, thay `new URL('/ws', window.location.origin)` bằng helper:
     - Ưu tiên `import.meta.env.VITE_WS_URL` nếu có.
     - Nếu không, lấy origin từ `import.meta.env.VITE_API_BASE_URL` (nếu là URL tuyệt đối `https://api.hungnm.id.vn/api/v1` → đổi thành `wss://api.hungnm.id.vn/ws`).
     - Cuối cùng fallback về `window.location.origin` (giữ nguyên hành vi local dev proxy `/ws`).
   - Thêm `frontend/public/_redirects` với nội dung `/* /index.html 200` cho React Router trên Cloudflare Pages.
2. **Cập nhật Backend cho AWS S3 & Media Pipeline (`ffmpeg`):**
   - Trong `MinioConfig.java`: thêm `@Value("${minio.region:us-east-1}") private String region` và `@Value("${minio.auto-create-bucket:true}") private boolean autoCreateBucket`. Truyền `.region(region)` vào `MinioClient.builder()` và chỉ chạy khối `bucketExists`/`makeBucket`/`setBucketPolicy` khi `autoCreateBucket == true`.
   - Trong `application-prod.yml`:
     - Bổ sung `spring.elasticsearch.uris: ${ELASTICSEARCH_URIS:http://elasticsearch:9200}` và `spring.rabbitmq.host: ${SPRING_RABBITMQ_HOST:rabbitmq}`, `port: ${SPRING_RABBITMQ_PORT:5672}`, `username/password` từ env.
     - Bổ sung `minio.endpoint: ${MINIO_ENDPOINT:https://s3.ap-southeast-1.amazonaws.com}`, `minio.region: ${MINIO_REGION:ap-southeast-1}`, `minio.auto-create-bucket: false`, `minio.public-url: ${MINIO_PUBLIC_URL}`.
     - Bổ sung `app.chat.peer.*`, `app.media.*` và `management.endpoint.health.show-details: never` cho production.
   - Trong `backend/Dockerfile`: đổi `apk add --no-cache wget curl` → `apk add --no-cache wget curl ffmpeg` để `MediaUploadProperties.ffmpeg` (`/usr/bin/ffmpeg`) sẵn sàng xử lý video.
3. **Kiểm tra CORS & Cookie cho mô hình `chosinhvien.hungnm.id.vn` ↔ `api.hungnm.id.vn`:**
   - Xác nhận `SecurityConfig.java` cho phép `allowCredentials(true)` với `app.allowed-origins` = `https://chosinhvien.hungnm.id.vn` và không dùng wildcard `*`.
   - Xác nhận `AuthController.java` vẫn giữ `SameSite=Lax`, `HttpOnly=true`, `Secure=true` (hợp lệ cho same-site `chosinhvien.hungnm.id.vn` ↔ `api.hungnm.id.vn`).
4. **Chuẩn hóa Monorepo Git:**
   - Sao lưu git remote hiện tại của `backend/` (`git@github.com:hugnmz/CSV_BE.git`) nếu cần giữ lịch sử cũ ở repo backup.
   - Gỡ nested `backend/.git`, khởi tạo git repo ở thư mục gốc (`git init -b main`), kiểm tra `git status` chắc chắn **không có file secret** (`.env.prod`, `.env.tunnel`, `ops/chat-lab/lab.env`, `*.secret`, `*.pem`) lọt vào staging.
   - Kết nối tới GitHub Monorepo mới và push commit nền tảng đầu tiên.

## Todo

- [ ] Cập nhật `frontend/src/service/chat/RealtimeSession.ts` hỗ trợ cross-subdomain WebSocket origin
- [ ] Tạo `frontend/public/_redirects` cho Cloudflare Pages SPA fallback
- [ ] Cập nhật `MinioConfig.java` hỗ trợ `minio.region` và `minio.auto-create-bucket`
- [ ] Cập nhật `application-prod.yml` đủ cấu hình S3, ES, RabbitMQ, ClamAV, Coturn
- [ ] Bổ sung `ffmpeg` vào `backend/Dockerfile`
- [ ] Chạy `cd backend && ./mvnw compile -B` và `cd frontend && npm run lint && npm run build`
- [ ] Gộp git Monorepo sạch, quét secret trước khi push lên GitHub

## Success Criteria

- `cd backend && ./mvnw compile -B` thoát mã 0.
- `cd frontend && npm run lint && npm run build` thoát mã 0, `dist/_redirects` tồn tại.
- `git status` ở root sạch, không chứa file `.env*` thực tế hay khóa bí mật, push thành công lên nhánh `main` của Monorepo trên GitHub.
