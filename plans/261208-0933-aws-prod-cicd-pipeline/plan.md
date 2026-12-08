---
title: "Production CI/CD Pipeline trên AWS (Chợ Sinh Viên)"
description: "Xây dựng pipeline CI/CD chuẩn production từ GitHub Monorepo lên AWS (ap-southeast-1) + Cloudflare Pages, chạy đủ toàn bộ dịch vụ (BE, Postgres, Redis, ES, RabbitMQ, ClamAV, Coturn) trong ngân sách $150/6 tháng."
status: pending
priority: P1
effort: "2-3d"
tags: [cicd, aws, cloudflare-pages, docker, coturn, s3, ssm]
created: 2026-12-08
---

# Production CI/CD Pipeline trên AWS (Chợ Sinh Viên)

## Overview

Chuẩn hóa quy trình từ code đến deploy production trên AWS (`ap-southeast-1`) cho toàn bộ hệ thống Chợ Sinh Viên với tổng chi phí dự kiến **~$11–14/tháng** (~$69–84 / 6 tháng trong hạn mức $150 AWS Credits, bật on-demand ~4–6 giờ/ngày + Auto-Stop ban đêm).

### Kiến trúc mục tiêu

```
GitHub Monorepo (backend/ + frontend/ + deploy/)
  ├─ CI (mỗi PR & push main): FE lint/build + BE compile + gitleaks (KHÔNG cần bật EC2)
  └─ CD (tag v*.*.* hoặc workflow_dispatch + Approve trên Environment "production"):
       ├─ FE ──► Cloudflare Pages (chosinhvien.hungnm.id.vn, $0, zero-downtime)
       └─ BE ──► AWS OIDC ──► Amazon ECR (tag <git-sha>)
                    ──► Auto-Start EC2 (nếu đang tắt)
                    ──► AWS SSM Run Command (KHÔNG mở port 22 SSH)
                    ──► EC2 c7i-flex.large (nâng cấp từ coturn-server, 4 GB RAM, 25 GB EBS, EIP 18.136.159.20):
                          • Caddy Reverse Proxy (api.hungnm.id.vn → BE :8089 + /ws)
                          • Spring Boot BE + PostgreSQL 16 + Redis 7 + ES 8.13 + RabbitMQ 3.13 + ClamAV 1.5.4
                          • Coturn systemd (turn.hungnm.id.vn, UDP/TLS giữ nguyên)
                          • AWS S3 (media quarantine/public/private + nightly DB backups)
                          • Healthcheck /actuator/health + Auto-Rollback về .last-good-release
```

## Brainstorm Contract

- **Outcome:** Monorepo duy nhất trên GitHub với CI tự động, CD có cổng duyệt `production`, đẩy FE lên Cloudflare Pages và BE lên EC2 qua OIDC + ECR + SSM có auto-rollback; toàn bộ dịch vụ (kể cả ClamAV, RabbitMQ, ES, Coturn) vận hành đủ tính năng và sẵn sàng cho chat P2P + video call 1-1.
- **Constraints:** Ngân sách $150/6 tháng (`ap-southeast-1`); tận dụng nâng cấp chính EC2 `coturn-server` hiện tại lên `c7i-flex.large` (4 GB RAM, 25 GB EBS) giữ nguyên EIP `18.136.159.20`; dùng AWS S3 thay MinIO; không lưu AWS static key trên GitHub; không mở SSH 22 công khai.
- **Non-goals:** Không chuyển search từ Elasticsearch sang PostgreSQL; giữ nguyên ClamAV; không dựng Staging/K8s/RDS; không nâng cấp chat sang RabbitMQ STOMP Relay trong đợt này (tách thành kế hoạch riêng sau khi CI/CD chạy ổn).
- **Extension trace:** Khi giai đoạn sau nâng cấp chat realtime sang RabbitMQ STOMP Relay hoặc tách thêm Media Worker EC2 / ECS, hợp đồng CI/CD (**GitHub OIDC → ECR immutable `<git-sha>` → SSM Parameter Store `/csv/prod/*` → S3 buckets → Cloudflare Pages FE**) giữ nguyên hoàn toàn; chỉ cần thêm target tag/service vào `deploy/docker-compose.aws.yml` hoặc ECS Task Definition.

## Goals

| # | Goal | Priority |
|---|---|---|
| 1 | Gộp Monorepo sạch và vá 3 điểm chặn production (FE WebSocket origin, `ffmpeg` trong BE image, S3 config trong `application-prod.yml`) | P1 |
| 2 | Dựng hạ tầng AWS chuẩn bảo mật (nâng cấp EC2 `c7i-flex.large`, 4 S3 buckets, ECR, IAM OIDC, SSM Parameter Store) | P1 |
| 3 | Hoàn thiện runtime Docker Compose + Caddy + Auto-Rollback + Backup S3 + EventBridge Auto-Stop | P1 |
| 4 | Cấu hình Cloudflare DNS (`chosinhvien.`, `api.`, `turn.`) & Cloudflare Pages cho FE | P1 |
| 5 | Viết 3 GitHub Actions workflows (`ci.yml`, `deploy-prod.yml`, `ec2-power.yml`) | P1 |
| 6 | Diễn tập E2E deploy, kiểm tra rollback tự động, upload media (S3+RabbitMQ+ClamAV) và cấp TURN credential Coturn | P1 |

## Phases

| # | Phase | Status |
|---|---|---|
| 1 | [Phase 1: Monorepo & App Production Readiness](./phase-01-start.md) | Pending |
| 2 | [Phase 2: AWS Infra, S3, ECR, OIDC & Secrets](./phase-02-aws-infra-s3-ecr-oidc.md) | Pending |
| 3 | [Phase 3: EC2 Runtime, Caddy, Rollback & Backups](./phase-03-ec2-runtime-caddy-backups.md) | Pending |
| 4 | [Phase 4: Cloudflare DNS & Cloudflare Pages](./phase-04-cloudflare-dns-and-pages.md) | Pending |
| 5 | [Phase 5: GitHub Actions CI/CD & Power Control](./phase-05-github-actions-cicd-workflows.md) | Pending |
| 6 | [Phase 6: E2E Verification, Rollback Drill & Coturn Smoke Test](./phase-06-e2e-verification-rollback-coturn.md) | Pending |

## Success Criteria

- [ ] Push/PR vào `main` chạy CI xanh hoàn toàn không phụ thuộc EC2.
- [ ] Release tag `v*.*.*` (sau bước Approve trên GitHub Environment `production`) tự động deploy FE lên Cloudflare Pages và BE lên EC2 qua OIDC + ECR + SSM (không SSH key, không AWS access key tĩnh).
- [ ] `https://chosinhvien.hungnm.id.vn` đăng nhập Google OAuth (HttpOnly cookie), chat realtime `/ws`, tìm kiếm Elasticsearch, và upload media (S3 → RabbitMQ → ClamAV → S3 public/private) hoạt động đầy đủ.
- [ ] Diễn tập deploy bản lỗi kích hoạt auto-rollback về image ổn định trước đó mà không làm mất dịch vụ.
- [ ] BE cấp đúng TURN REST HMAC credential cho `turn.hungnm.id.vn`, backup Postgres lên S3 chạy được, và EventBridge Auto-Stop dừng EC2 đúng giờ ban đêm.

<!-- slug: aws-prod-cicd-pipeline -->
