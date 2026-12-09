#!/usr/bin/env bash
# Script khởi tạo 1 lần trên EC2 Ubuntu 24.04 (chạy với quyền root/sudo qua SSM Session Manager).
# An toàn để chạy lại (idempotent); KHÔNG chạm vào cấu hình coturn hay certbot.
set -euo pipefail

if [ "$(id -u)" -ne 0 ]; then
  echo "❌ Vui lòng chạy bằng sudo: sudo bash $0"
  exit 1
fi

echo "==> [1/5] Tạo Swap 2 GB (nếu chưa có)"
if ! swapon --show | grep -q '/swapfile'; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
  sysctl -w vm.swappiness=20 >/dev/null
  echo 'vm.swappiness=20' > /etc/sysctl.d/99-csv-swap.conf
  echo "    Đã bật swap 2 GB."
else
  echo "    Swap đã tồn tại, bỏ qua."
fi

echo "==> [2/5] Cài tiện ích cơ bản (curl, jq, unzip, ca-certificates)"
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq curl jq unzip ca-certificates gnupg

echo "==> [3/5] Cài Docker Engine & Compose Plugin (nếu chưa có)"
if ! command -v docker >/dev/null 2>&1; then
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "${VERSION_CODENAME}") stable" \
    > /etc/apt/sources.list.d/docker.list
  apt-get update -qq
  apt-get install -y -qq docker-ce docker-ce-cli containerd.io docker-compose-plugin
  systemctl enable --now docker
  usermod -aG docker ubuntu || true
else
  echo "    Docker đã được cài đặt: $(docker --version)"
fi

echo "==> [4/5] Cài AWS CLI v2 (nếu chưa có)"
if ! command -v aws >/dev/null 2>&1; then
  ARCH="$(uname -m)"
  curl -fsSL "https://awscli.amazonaws.com/awscli-exe-linux-${ARCH}.zip" -o /tmp/awscliv2.zip
  unzip -q /tmp/awscliv2.zip -d /tmp
  /tmp/aws/install
  rm -rf /tmp/aws /tmp/awscliv2.zip
else
  echo "    AWS CLI đã được cài đặt: $(aws --version)"
fi

echo "==> [5/5] Tạo thư mục /opt/csv, /etc/caddy/certs và cron backup 23:55 ICT (16:55 UTC)"
mkdir -p /opt/csv /etc/caddy/certs
chmod 750 /opt/csv
chmod 700 /etc/caddy/certs

CRON_FILE="/etc/cron.d/csv-postgres-backup"
cat > "${CRON_FILE}" <<'EOF'
SHELL=/bin/bash
PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
# Chạy lúc 16:55 UTC = 23:55 ICT hằng đêm (trước giờ EventBridge Auto-Stop 00:30 ICT)
55 16 * * * root /opt/csv/backup-postgres.sh >> /var/log/csv-backup.log 2>&1
EOF
chmod 644 "${CRON_FILE}"

echo "==> Kiểm tra nhanh trạng thái Coturn và tài nguyên:"
systemctl is-active coturn && echo "    Coturn: active" || echo "⚠️  Coturn chưa active"
free -h
echo "✅ Bootstrap EC2 hoàn tất! Bước tiếp theo: đặt Cloudflare Origin Cert vào /etc/caddy/certs/origin.pem & origin.key (chmod 600)."
