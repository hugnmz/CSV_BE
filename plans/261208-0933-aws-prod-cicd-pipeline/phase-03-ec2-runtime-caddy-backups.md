---
title: "Phase 3: EC2 Runtime, Caddy, Rollback & Backups"
status: todo
---

# Phase 3: EC2 Runtime, Caddy, Rollback & Backups

## Overview

Cấu hình môi trường chạy Docker Compose production trên EC2 `c7i-flex.large` song song an toàn với `coturn` systemd, thiết lập Caddy reverse proxy (`api.hungnm.id.vn`), script deploy có healthcheck + auto-rollback, backup PostgreSQL lên S3 và lịch tự động tắt EC2 ban đêm chống cháy credits.

## Requirements

- [ ] EC2 có 2 GB swap, Docker Engine + Compose plugin, Security Group khóa chặt (bỏ SSH 22 công khai, chỉ mở 443 cho IP Cloudflare, giữ nguyên port 80 cho Certbot Coturn và các port Coturn `3478`, `5349`, `49152–65535`).
- [ ] Toàn bộ dịch vụ BE chạy ổn định trong 4 GB RAM + 2 GB swap: `backend`, `postgres`, `redis`, `elasticsearch` (`-Xms384m -Xmx384m`), `rabbitmq`, `clamav`, `caddy`.
- [ ] Script `deploy/deploy-ec2.sh` chạy idempotent qua AWS SSM: kéo secrets từ SSM Parameter Store → backup DB trước deploy → pull image `<git-sha>` từ ECR → swap container `backend` → đợi `/actuator/health` → **tự động rollback** về `.last-good-release` nếu healthcheck lỗi.
- [ ] Backup PostgreSQL lên `s3://csv-prod-db-backups/` và EventBridge Auto-Stop dừng EC2 lúc 00:30 ICT mỗi đêm.

## Files to Create / Modify

- Create: `deploy/docker-compose.aws.yml` (stack production trên EC2 với memory limits, healthchecks, `restart: unless-stopped`, log rotation `max-size: 10m`).
- Create: `deploy/Caddyfile` (reverse proxy `api.hungnm.id.vn:443` → `backend:8089`, hỗ trợ WebSocket `/ws`, dùng Cloudflare Origin Certificate để không tranh port 80 với Certbot của Coturn).
- Create: `deploy/deploy-ec2.sh` (script deploy + healthcheck + auto-rollback, chạy bởi SSM trên `/opt/csv`).
- Create: `deploy/backup-postgres.sh` (cron & pre-deploy script `pg_dump` → `gzip` → `aws s3 cp`).
- Create: `deploy/bootstrap-ec2.sh` (script khởi tạo 1 lần trên EC2: tạo swap 2 GB, cài Docker + AWS CLI + `jq`, tạo `/opt/csv`, cài cron backup).

## Implementation Steps

1. **Thiết kế `deploy/docker-compose.aws.yml` (cô lập mạng nội bộ, giới hạn RAM rõ ràng):**
   - Network `internal_net` (internal) + `edge_net` (cho `caddy` mở 443 và `backend` gọi S3/OAuth).
   - Services & giới hạn RAM tối ưu cho `c7i-flex.large` (4 GB RAM + 2 GB swap):
     - `caddy` (`caddy:2-alpine`, mem_limit `64m`, chỉ publish `443:443` với Cloudflare Origin Certs tại `/etc/caddy/certs` → **giữ nguyên port 80** cho `certbot --standalone` của Coturn).
     - `backend` (`${ECR_REGISTRY}/csv-backend:${IMAGE_TAG}`, mem_limit `768m`, `JAVA_OPTS=-XX:MaxRAMPercentage=65.0`, `env_file: .env.prod`, `SPRING_PROFILES_ACTIVE=prod`, expose chỉ loopback `127.0.0.1:8089:8089` cho healthcheck nội bộ từ `deploy-ec2.sh`).
     - `postgres` (`postgres:16-alpine`, mem_limit `384m`, volume `postgres_prod_data`).
     - `redis` (`redis:7-alpine`, `--appendonly yes --maxmemory 96mb --maxmemory-policy allkeys-lru`, mem_limit `128m`).
     - `elasticsearch` (`docker.elastic.co/elasticsearch/elasticsearch:8.13.4`, `discovery.type=single-node`, `xpack.security.enabled=false`, `ES_JAVA_OPTS=-Xms384m -Xmx384m`, mem_limit `640m`).
     - `rabbitmq` (`rabbitmq:3.13-alpine`, mem_limit `256m`, auth từ env `RABBITMQ_DEFAULT_USER`/`PASS`).
     - `clamav` (`clamav/clamav:1.5.4`, mem_limit `1536m`, volume `clamav_prod_data`, `start_period: 150s`).
   - Tất cả container đều có `restart: unless-stopped` và `logging` (`json-file`, `max-size: 10m`, `max-file: 3`).
2. **Thiết kế `deploy/Caddyfile`:**
   - Lắng nghe `api.hungnm.id.vn:443` với `tls /etc/caddy/certs/origin.pem /etc/caddy/certs/origin.key` (Cloudflare SSL **Full (Strict)**).
   - Chặn `/actuator/*` từ bên ngoài Internet (`respond /actuator/* 404`), chỉ cho kiểm tra qua `127.0.0.1:8089/actuator/health` trên EC2.
   - `reverse_proxy backend:8089` (tự động xử lý WebSocket Upgrade cho `/ws`).
3. **Thiết kế `deploy/deploy-ec2.sh` (Deploy + Auto-Rollback chuẩn production):**
   - Tham số đầu vào: `<IMAGE_TAG>` (commit SHA từ ECR) và `<ECR_REGISTRY>`.
   - Quy trình:
     1. Kéo `aws ssm get-parameters-by-path --path /csv/prod --with-decryption` ra `/opt/csv/.env.prod.tmp` (`chmod 600`), atomic `mv` sang `/opt/csv/.env.prod` (không in secret ra stdout).
     2. Chạy `deploy/backup-postgres.sh` (nếu Postgres đang chạy) để có bản snapshot ngay trước khi migrate/deploy.
     3. Đăng nhập ECR (`aws ecr get-login-password | docker login`).
     4. Lưu `CURRENT_TAG` hiện đang chạy vào `/opt/csv/.last-good-release`.
     5. Đảm bảo infra nền (`postgres`, `redis`, `elasticsearch`, `rabbitmq`, `clamav`, `caddy`) đang chạy (`docker compose up -d`).
     6. `IMAGE_TAG=$NEW_TAG docker compose pull backend && IMAGE_TAG=$NEW_TAG docker compose up -d --no-deps backend`.
     7. Vòng lặp kiểm tra `curl -fsS http://127.0.0.1:8089/actuator/health` mỗi 3 giây (tối đa 90 giây).
     8. **Nếu FAIL:** in 50 dòng log cuối của `csv-backend`, khôi phục `IMAGE_TAG=$(cat /opt/csv/.last-good-release)`, chạy lại `docker compose up -d --no-deps backend`, kiểm tra health sau rollback và `exit 1` để GitHub Actions báo đỏ.
     9. **Nếu PASS:** cập nhật `.last-good-release`, dọn image thừa (`docker image prune -f --filter "until=24h"`).
4. **Hardening EC2, Backup & Auto-Stop:**
   - Chạy `deploy/bootstrap-ec2.sh` 1 lần qua SSM Session Manager (tạo 2 GB swap, cài Docker, cài cron backup lúc **23:55 ICT** trước giờ Auto-Stop).
   - Tạo **AWS EventBridge Scheduler** (`cron(30 17 * * ? *)` UTC = **00:30 ICT hằng ngày**) gọi `ec2:StopInstances` cho EC2 App (free tier $0).
   - Cập nhật Security Group `coturn-sg`: xóa TCP `22` `0.0.0.0/0`, thêm TCP `443` giới hạn nguồn bằng dải IP Cloudflare, giữ nguyên TCP `80` và các port Coturn.

## Todo

- [x] Tạo `deploy/docker-compose.aws.yml` với đầy đủ 7 service, memory limits & healthchecks
- [x] Tạo `deploy/Caddyfile` dùng Cloudflare Origin Cert (không tranh port 80 với Certbot Coturn)
- [x] Tạo `deploy/deploy-ec2.sh` có fetch SSM Parameter Store + pre-deploy backup + healthcheck + auto-rollback
- [x] Tạo `deploy/backup-postgres.sh` & `deploy/bootstrap-ec2.sh`
- [ ] Bootstrap EC2 qua AWS SSM Session Manager, đặt Cloudflare Origin Cert vào `/etc/caddy/certs/`
- [ ] Khóa Security Group (bỏ SSH 22 public, mở 443 cho IP Cloudflare) và tạo EventBridge Auto-Stop 00:30 ICT

## Success Criteria

- Trên EC2: `free -h` hiển thị 4 GB RAM + 2 GB swap; `docker compose -f /opt/csv/docker-compose.aws.yml ps` tất cả service `healthy`.
- `sudo systemctl status coturn` vẫn `active (running)` và `sudo certbot renew --dry-run` thành công.
- `deploy/backup-postgres.sh` đẩy thành công file `.sql.gz` lên `s3://csv-prod-db-backups/`.
- Port 22 không còn mở ra Internet; quản trị EC2 vào được bằng `aws ssm start-session`.
