---
title: "Phase 2: AWS Infra, S3, ECR, OIDC & Secrets"
status: todo
---

# Phase 2: AWS Infra, S3, ECR, OIDC & Secrets

## Overview

Chuẩn bị toàn bộ tài nguyên AWS tại region `ap-southeast-1` theo nguyên tắc tối ưu AWS Credits ($150/6 tháng) và bảo mật zero-static-key: nâng cấp EC2 `coturn-server` hiện có, tạo S3 buckets, Amazon ECR, IAM Role OIDC cho GitHub Actions, Instance Profile cho EC2, và lưu toàn bộ secrets trong SSM Parameter Store.

## Requirements

- [ ] Nâng cấp chính EC2 `coturn-server` hiện có lên `c7i-flex.large` (2 vCPU, 4 GB RAM) và mở rộng EBS `gp3` 8 GB → 25 GB, giữ nguyên Coturn + Certbot SSL + Elastic IP `18.136.159.20`.
- [ ] Tạo đủ 4 S3 buckets cho media (quarantine, public, private) + backup DB, cấu hình CORS và Lifecycle tự dọn rác.
- [ ] Tạo Amazon ECR repository `csv-backend` (`IMMUTABLE` tag) với Lifecycle Policy giữ tối đa 5 image.
- [ ] Thiết lập GitHub OIDC IAM Role (không dùng AWS Access Key tĩnh trong GitHub Secrets) và EC2 Instance Profile (cho SSM + ECR pull + SSM Parameter Store read + S3 backup).
- [ ] Lưu toàn bộ biến bí mật production vào AWS SSM Parameter Store dưới tiền tố `/csv/prod/` (dạng `SecureString`).

## Files to Create / Modify

- Create: `deploy/aws/iam-github-oidc-policy.json` (template IAM policy tối thiểu cho GitHub Actions OIDC).
- Create: `deploy/aws/iam-ec2-role-policy.json` (template IAM policy tối thiểu cho EC2 Instance Profile).
- Create: `deploy/aws/s3-cors-quarantine.json` (cấu hình CORS cho bucket quarantine nhận presigned POST/PUT từ `https://chosinhvien.hungnm.id.vn`).
- Create: `deploy/aws/ecr-lifecycle-policy.json` (giữ 5 image gần nhất, tự xóa untagged sau 1 ngày).
- Create: `deploy/aws/ssm-params.example.txt` (danh sách tên key cần nạp vào `/csv/prod/*` — tuyệt đối không chứa giá trị thật).

## Implementation Steps

1. **Nâng cấp EC2 `coturn-server` hiện có (giữ nguyên Coturn & EIP `18.136.159.20`):**
   - Đảm bảo instance đang ở trạng thái `Stopped`.
   - Đổi Instance Type từ `t3.micro` → `c7i-flex.large` (2 vCPU, 4 GB RAM).
   - Mở rộng EBS volume `gp3` từ 8 GiB → 25 GiB.
   - Gắn Tag cho EC2: `Project=chosinhvien`, `Environment=prod`, `Role=app-coturn` (dùng làm điều kiện khóa quyền cho IAM OIDC & SSM).
   - Start instance, mở rộng phân vùng OS (`sudo growpart /dev/nvme0n1 1 && sudo resize2fs /dev/nvme0n1p1` nếu chưa tự giãn) và kiểm tra `sudo systemctl status coturn` vẫn active.
2. **Tạo 4 AWS S3 Buckets (`ap-southeast-1`):**
   - `csv-prod-media-quarantine`: **Block all public access**, gắn CORS `deploy/aws/s3-cors-quarantine.json` cho origin `https://chosinhvien.hungnm.id.vn` (`POST`, `PUT`, `HEAD`, `OPTIONS`), gắn Lifecycle xóa object cũ > 3 ngày.
   - `csv-prod-listing-public`: chỉ cho phép `s3:GetObject` public (bucket policy public-read chỉ cho GET ảnh tin đăng).
   - `csv-prod-chat-private`: **Block all public access** (chỉ đọc qua presigned GET URL ngắn hạn do BE ký).
   - `csv-prod-db-backups`: **Block all public access**, Lifecycle tự xóa sau **14 ngày**.
   - Tạo IAM credentials tối thiểu cho Media (`csv-media-app` giới hạn 3 bucket media; `csv-media-signer` chỉ có quyền `s3:PutObject` + multipart vào `csv-prod-media-quarantine/*`).
3. **Tạo Amazon ECR Repository:**
   - Tạo private repo `csv-backend` ở `ap-southeast-1`, bật `imageTagMutability: IMMUTABLE` (chỉ tag theo `<git-sha>`).
   - Áp dụng `deploy/aws/ecr-lifecycle-policy.json` giữ 5 image gần nhất.
4. **Cấu hình IAM Roles (OIDC + EC2 Instance Profile):**
   - Tạo IAM OIDC Provider `https://token.actions.githubusercontent.com` (`aud: sts.amazonaws.com`).
   - Tạo IAM Role `github-actions-csv-deploy` với Trust Policy khóa chặt repo và `environment:production` / `main`, gắn policy `deploy/aws/iam-github-oidc-policy.json`:
     - `ecr:GetAuthorizationToken` + push/pull đúng repo `csv-backend`.
     - `ssm:SendCommand` (chỉ tới EC2 có tag `Project=chosinhvien` và document `AWS-RunShellScript`), `ssm:GetCommandInvocation`, `ssm:DescribeInstanceInformation`.
     - `ec2:DescribeInstances`, `ec2:StartInstances`, `ec2:StopInstances` (với điều kiện `aws:ResourceTag/Project=chosinhvien`).
   - Tạo IAM Role `csv-ec2-prod-role` (gắn vào EC2 Instance Profile):
     - Managed policy: `AmazonSSMManagedInstanceCore`, `AmazonEC2ContainerRegistryReadOnly`.
     - Inline policy (`deploy/aws/iam-ec2-role-policy.json`): `ssm:GetParametersByPath` trên `/csv/prod/*` và `s3:PutObject` trên `csv-prod-db-backups/*`.
5. **Nạp toàn bộ cấu hình & secrets vào AWS SSM Parameter Store (`/csv/prod/*`):**
   - Nạp các tham số `SecureString` theo `deploy/aws/ssm-params.example.txt`:
     - DB: `DB_NAME`, `DB_USER`, `DB_PASSWORD`
     - Auth/OAuth: `JWT_SECRET`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI` (`https://chosinhvien.hungnm.id.vn/auth/callback`)
     - Origin/CORS: `CHAT_ALLOWED_ORIGINS` (`https://chosinhvien.hungnm.id.vn`)
     - RabbitMQ: `RABBITMQ_USER`, `RABBITMQ_PASSWORD`
     - S3/Media: `MINIO_ENDPOINT`, `MINIO_PUBLIC_URL`, `MINIO_REGION`, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `MEDIA_QUARANTINE_BUCKET`, `MEDIA_PUBLIC_BUCKET`, `MEDIA_PRIVATE_BUCKET`, `MEDIA_MINIO_SIGNER_ACCESS_KEY`, `MEDIA_MINIO_SIGNER_SECRET_KEY`, `MEDIA_UPLOAD_ENABLED=true`, `MEDIA_WORKER_ENABLED=true`
     - Chat & Coturn: `CHAT_DURABLE_ENABLED=true`, `CHAT_ATTACHMENTS_ENABLED=true`, `CHAT_PEER_ENABLED=true`, `CHAT_TURN_URLS=stun:turn.hungnm.id.vn:3478,turn:turn.hungnm.id.vn:3478?transport=udp,turn:turn.hungnm.id.vn:3478?transport=tcp,turns:turn.hungnm.id.vn:5349?transport=tcp`, `CHAT_TURN_SHARED_SECRET` (khớp `static-auth-secret` trong `/etc/turnserver.conf`), `CHAT_TURN_CONTROL_ENABLED=false`
6. **Thiết lập AWS Budgets Alarm:**
   - Tạo AWS Budget cảnh báo email khi chi phí tháng chạm **$15** và **$20**.

## Todo

- [ ] Viết các file template IAM / S3 CORS / ECR Lifecycle / SSM param list dưới `deploy/aws/`
- [ ] Nâng cấp EC2 `coturn-server` lên `c7i-flex.large`, mở rộng EBS lên 25 GB, gắn tags
- [ ] Tạo 4 S3 buckets (`quarantine`, `public`, `private`, `db-backups`) + CORS + Lifecycle + IAM credentials
- [ ] Tạo Amazon ECR repo `csv-backend` + Lifecycle Policy
- [ ] Tạo IAM OIDC Provider + Role `github-actions-csv-deploy` và EC2 Role `csv-ec2-prod-role`
- [ ] Nạp đủ tham số `/csv/prod/*` vào SSM Parameter Store và bật AWS Budgets Alarm

## Success Criteria

- `aws ec2 describe-instances` xác nhận EC2 đang là `c7i-flex.large`, EBS 25 GB, gắn Instance Profile `csv-ec2-prod-role`, EIP giữ nguyên `18.136.159.20`.
- `aws ssm describe-instance-information` hiển thị EC2 có `PingStatus: Online`.
- `aws ecr describe-repositories --repository-names csv-backend` tồn tại cùng lifecycle policy.
- `aws ssm get-parameters-by-path --path /csv/prod --query 'Parameters[].Name'` liệt kê đủ toàn bộ key cấu hình (không in giá trị).
