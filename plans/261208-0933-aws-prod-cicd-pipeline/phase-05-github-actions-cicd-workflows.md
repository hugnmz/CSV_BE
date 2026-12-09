---
title: "Phase 5: GitHub Actions CI/CD & Power Control"
status: todo
---

# Phase 5: GitHub Actions CI/CD & Power Control

## Overview

Xây dựng bộ 3 workflow GitHub Actions chuẩn production: `ci.yml` (kiểm tra code & quét secret mỗi PR/push không cần bật EC2), `deploy-prod.yml` (triển khai có phê duyệt qua OIDC → ECR → SSM + Cloudflare Pages), và `ec2-power.yml` (bật/tắt EC2 1 nút bấm từ GitHub).

## Requirements

- [ ] GitHub Environment `production` có Required Reviewers để chặn deploy tự động khi chưa duyệt.
- [ ] Không lưu AWS Access Key dài hạn trên GitHub; xác thực 100% qua OIDC (`id-token: write`).
- [ ] `deploy-prod.yml` hỗ trợ deploy cả stack hoặc chọn riêng `backend`/`frontend`, chống chạy chồng bằng `concurrency`, tự bật EC2 nếu đang `stopped`, chờ SSM Online, chạy `/opt/csv/deploy-ec2.sh` có auto-rollback và chạy smoke test sau deploy.
- [ ] `ec2-power.yml` cho phép kiểm tra trạng thái, bật EC2 (đợi container healthy) và tắt EC2 (chạy backup DB trước khi stop) từ điện thoại hoặc trình duyệt.

## Files to Create / Modify

- Delete: `.github/workflows/ci-cd.yml` (workflow GHCR cũ).
- Create: `.github/workflows/ci.yml`
- Create: `.github/workflows/deploy-prod.yml`
- Create: `.github/workflows/ec2-power.yml`

## Implementation Steps

1. **Thiết lập GitHub Repository Settings & Environment `production`:**
   - Tạo Environment `production`, bật **Required reviewers** (thêm tài khoản GitHub của bạn).
   - Khai báo Variables (không nhạy cảm) ở Environment/Repo:
     - `AWS_REGION=ap-southeast-1`
     - `AWS_ROLE_ARN=arn:aws:iam::<ACCOUNT_ID>:role/github-actions-csv-deploy`
     - `ECR_REPOSITORY=csv-backend`
     - `EC2_INSTANCE_ID=<i-xxxxxxxxxxxxxxxxx>`
     - `CLOUDFLARE_PAGES_PROJECT=chosinhvien`
     - `VITE_API_BASE_URL=https://api.hungnm.id.vn/api/v1`
     - `VITE_WS_URL=wss://api.hungnm.id.vn/ws`
     - `VITE_MEDIA_PIPELINE_ENABLED=true`
   - Khai báo Secrets ở Environment `production`: `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`.
2. **Viết `.github/workflows/ci.yml` (chạy trên `push` `main` & `pull_request`):**
   - `permissions: contents: read`
   - Path filtering (`dorny/paths-filter`):
     - `backend-ci`: setup Java 21 Temurin + Maven cache → `cd backend && ./mvnw compile -B`.
     - `frontend-ci`: setup Node 24 + npm cache → `cd frontend && npm ci && npm run lint && npm run build`.
     - `secret-scan`: `gitleaks/gitleaks-action` rà soát commit không lọt `.env`, AWS key hay `static-auth-secret`.
3. **Viết `.github/workflows/deploy-prod.yml` (chạy khi push tag `v*.*.*` hoặc `workflow_dispatch` với input `deploy_target: [all, backend, frontend]`):**
   - `concurrency: { group: deploy-production, cancel-in-progress: false }`
   - `permissions: { id-token: write, contents: read }`
   - `environment: production`
   - Job `deploy-frontend` (khi `deploy_target` là `all` hoặc `frontend`):
     - `npm ci && npm run build` với `VITE_API_BASE_URL`, `VITE_WS_URL`, `VITE_MEDIA_PIPELINE_ENABLED` từ `vars`.
     - `cloudflare/wrangler-action` chạy `pages deploy frontend/dist --project-name=${{ vars.CLOUDFLARE_PAGES_PROJECT }}`.
   - Job `deploy-backend` (khi `deploy_target` là `all` hoặc `backend`):
     - `aws-actions/configure-aws-credentials@v4` via OIDC (`role-to-assume: ${{ vars.AWS_ROLE_ARN }}`).
     - `aws-actions/amazon-ecr-login@v2` + Docker Buildx GHA cache build & push `${{ env.ECR_REGISTRY }}/${{ vars.ECR_REPOSITORY }}:${{ github.sha }}`.
     - Đóng gói và đồng bộ thư mục `deploy/` (`docker-compose.aws.yml`, `Caddyfile`, `deploy-ec2.sh`, `backup-postgres.sh`) lên `/opt/csv` qua SSM (truyền base64 tar hoặc tải qua S3/git archive an toàn).
     - Kiểm tra trạng thái EC2 (`aws ec2 describe-instances`): nếu `stopped`, gọi `aws ec2 start-instances` + `aws ec2 wait instance-running`, sau đó poll `aws ssm describe-instance-information` tới khi `PingStatus == Online` (tối đa 180 giây).
     - Gọi `aws ssm send-command` chạy `/opt/csv/deploy-ec2.sh ${{ github.sha }} ${{ env.ECR_REGISTRY }}`, đợi `aws ssm wait command-executed` và lấy output kiểm tra exit code.
     - Smoke check public sau deploy: `curl -fsS https://chosinhvien.hungnm.id.vn/` và `curl -fsS https://api.hungnm.id.vn/api/v1/categories`.
4. **Viết `.github/workflows/ec2-power.yml` (`workflow_dispatch` với input `action: [status, start, stop]`):**
   - Dùng OIDC Role (`github-actions-csv-deploy`):
     - `status`: in trạng thái EC2 + ping SSM.
     - `start`: `aws ec2 start-instances` + đợi SSM Online + kiểm tra Docker health trên EC2.
     - `stop`: nếu SSM đang Online, chạy `/opt/csv/backup-postgres.sh` trước khi gọi `aws ec2 stop-instances`.
5. **Gỡ `.github/workflows/ci-cd.yml` cũ** để không xung đột trigger push `main`.

## Todo

- [x] Xóa `.github/workflows/ci-cd.yml` cũ
- [x] Tạo `.github/workflows/ci.yml` (path filter + BE compile + FE lint/build + gitleaks)
- [x] Tạo `.github/workflows/deploy-prod.yml` (OIDC + ECR `<git-sha>` + Cloudflare Pages + Auto-Start + SSM deploy + smoke check)
- [x] Tạo `.github/workflows/ec2-power.yml` (status / start / backup-before-stop)
- [ ] Thiết lập Environment `production` (Required reviewer), Variables và Secrets trên GitHub

## Success Criteria

- Push thử lên `main` chạy `ci.yml` xanh hoàn toàn mà không cần bật EC2.
- Trigger `deploy-prod.yml` dừng chờ ở bước Approve của Environment `production`.
- `ec2-power.yml` kiểm tra/bật/tắt EC2 thành công qua OIDC không cần AWS key tĩnh.
