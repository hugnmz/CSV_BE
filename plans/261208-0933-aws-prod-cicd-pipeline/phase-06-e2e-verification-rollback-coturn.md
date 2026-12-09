---
title: "Phase 6: E2E Verification, Rollback Drill & Coturn Smoke Test"
status: todo
---

# Phase 6: E2E Verification, Rollback Drill & Coturn Smoke Test

## Overview

Nghiệm thu toàn bộ pipeline CI/CD trên môi trường production thật: phát hành bản `v1.0.0`, kiểm thử mọi luồng nghiệp vụ chính (OAuth, Search ES, Upload S3+RabbitMQ+ClamAV, Chat STOMP, cấp credential Coturn), diễn tập auto-rollback khi deploy lỗi và xác nhận cơ chế backup + auto-stop bảo vệ ngân sách $150.

## Requirements

- [ ] Phát hành `v1.0.0` đi hết luồng Approve → Cloudflare Pages + OIDC/ECR/SSM thành công.
- [ ] Toàn bộ chức năng production hoạt động end-to-end: Google OAuth (HttpOnly cookie), Search Elasticsearch, Media Pipeline (S3 quarantine → RabbitMQ → ClamAV → WebP/ffmpeg → S3 public/private), Chat realtime `/ws`.
- [ ] BE cấp đúng TURN REST HMAC credential trỏ `turn.hungnm.id.vn`, Coturn thu thập được `srflx` và `relay` candidates song song với Caddy HTTPS.
- [ ] Diễn tập deploy bản lỗi kích hoạt auto-rollback về `.last-good-release` mà không làm sập production.
- [ ] Backup DB trên S3, `ec2-power.yml` và EventBridge Auto-Stop (00:30 ICT) hoạt động đúng.

## Files to Create / Modify

- No persistent code changes (chỉ tạo tag `v1.0.0` và có thể test tạm trên nhánh/tag thử nghiệm trong buổi diễn tập rollback rồi dọn sạch).

## Implementation Steps

1. **Phát hành Production đầu tiên (`v1.0.0`):**
   - Tạo và push tag `v1.0.0` lên GitHub.
   - Vào GitHub Actions → duyệt **Approve** trong Environment `production`.
   - Quan sát log của `deploy-frontend` (Cloudflare Pages) và `deploy-backend` (build image `csv-backend:<sha>`, auto-start EC2 nếu cần, SSM deploy & healthcheck pass).
2. **Kiểm thử chức năng Production (End-to-End):**
   - Mở `https://chosinhvien.hungnm.id.vn` trên Chrome và Safari/điện thoại:
     - Đăng nhập Google OAuth → kiểm tra F5/refresh token (cookie `HttpOnly` từ `api.hungnm.id.vn` được trình duyệt giữ và gửi lại bình thường).
     - Tìm kiếm/lọc bài đăng qua Elasticsearch.
     - Tạo bài đăng có ảnh/video → xác nhận ảnh upload lên `csv-prod-media-quarantine`, đi qua RabbitMQ + ClamAV + xử lý `WebP`/`ffmpeg`, xuất hiện từ `csv-prod-listing-public`.
     - Chat giữa 2 tài khoản qua `wss://api.hungnm.id.vn/ws` và gửi tệp đính kèm chat (tải qua presigned GET URL của `csv-prod-chat-private`).
3. **Kiểm thử kết nối BE ↔ Coturn AWS (`turn.hungnm.id.vn`):**
   - Xác nhận API cấp TURN credentials trả về `urls` của `turn.hungnm.id.vn` và cặp `username`/`credential` HMAC hợp lệ (không lộ `static-auth-secret`).
   - Thử kết nối P2P / Trickle ICE xác nhận thu thập đủ `srflx` và `relay` trỏ `18.136.159.20`.
   - Kiểm tra trên EC2 qua SSM: `sudo systemctl status coturn` active và `sudo certbot renew --dry-run` thành công (port 80 không bị Caddy chiếm).
   - *Ghi chú cấu hình trước khi mở Call Video 1-1:* kiểm tra `max-bps` trong `/etc/turnserver.conf` (tăng từ `300000` lên `1500000–2000000` để đảm bảo chất lượng video khi đi qua relay).
4. **Diễn tập Auto-Rollback (Rollback Drill):**
   - Đẩy 1 bản build cố ý làm `/actuator/health` thất bại (ví dụ biến cấu hình sai hoặc port health fail).
   - Trigger `deploy-prod.yml` → quan sát `deploy-ec2.sh` chờ healthcheck timeout → tự động khôi phục container về tag trong `.last-good-release` → workflow báo đỏ trên GitHub Actions nhưng `https://api.hungnm.id.vn/api/v1/categories` vẫn trả 200 OK bình thường.
5. **Nghiệm thu Backup, Power Control & Budget Safety:**
   - Kiểm tra S3 `csv-prod-db-backups/` có file `.sql.gz` hợp lệ tạo từ bước pre-deploy hoặc `backup-postgres.sh`.
   - Chạy thử `ec2-power.yml` (`action: stop` rồi `action: start`) và xác nhận EventBridge rule Auto-Stop `00:30 ICT`, CloudWatch `coturn-high-network-out` alarm, cùng AWS Budgets $15/$20 đều ở trạng thái Active.

## Todo

- [x] Tag `v1.0.0`, Approve deploy và xác nhận cả FE + BE lên xanh
- [ ] Kiểm thử Google OAuth, Elasticsearch, Media Pipeline (S3 + RabbitMQ + ClamAV) và Chat `/ws`
- [ ] Kiểm thử cấp TURN credential và ICE gathering (`srflx`/`relay`) với `turn.hungnm.id.vn`
- [ ] Diễn tập deploy lỗi và xác nhận auto-rollback khôi phục `.last-good-release`
- [ ] Xác nhận backup S3, `ec2-power.yml`, EventBridge Auto-Stop và Budgets Alarm

## Success Criteria

- Toàn bộ 5 nhóm kiểm thử trên đạt 100%, không còn bước thủ công bằng SSH key hay AWS Access Key tĩnh.
- Hệ thống sẵn sàng làm nền ổn định cho bước tiếp theo: nâng cấp chat realtime sang RabbitMQ STOMP Relay và tích hợp Video Call 1-1 trên Coturn.
