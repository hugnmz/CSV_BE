#!/usr/bin/env bash
# Đặt file này tại thư mục gốc repo: deploy.sh
# Quyền thực thi: chmod +x deploy.sh && ./deploy.sh
set -euo pipefail

echo "=========================================================="
echo "🚀 KHỞI CHẠY TRIỂN KHAI DỰ ÁN CHỢ SINH VIÊN (HOMELAB INFRA)"
echo "=========================================================="

# 1. Kiểm tra file .env.prod
if [ ! -f .env.prod ]; then
    echo "❌ LỖI: Không tìm thấy file .env.prod! Hãy tạo từ .env.prod.example"
    exit 1
fi

# 2. Kiểm tra Docker Network proxy_net (Nginx Proxy Manager)
if ! docker network inspect proxy_net >/dev/null 2>&1; then
    echo "⚠️ Docker Network 'proxy_net' chưa tồn tại. Đang tự động khởi tạo..."
    docker network create proxy_net
fi

echo "==> 1. Kéo code mới nhất từ repository"
git pull origin main

echo "==> 2. Đăng nhập GitHub Container Registry (GHCR)"
if [ -n "${GHCR_TOKEN:-}" ] && [ -n "${GHCR_USER:-}" ]; then
    echo "$GHCR_TOKEN" | docker login ghcr.io -u "$GHCR_USER" --password-stdin
else
    echo "ℹ️ Bỏ qua docker login (không phát hiện GHCR_USER / GHCR_TOKEN trong môi trường)."
fi

echo "==> 3. Kéo Docker image sản phẩm mới nhất"
docker compose -f docker-compose.prod.yml --env-file .env.prod pull

echo "==> 4. Khởi chạy / Cập nhật các service (Zero-downtime)"
docker compose -f docker-compose.prod.yml --env-file .env.prod up -d --remove-orphans

echo "==> 5. Dọn dẹp Docker images cũ để giải phóng dung lượng"
docker image prune -f

echo "==> 6. Trạng thái các container đang chạy:"
docker compose -f docker-compose.prod.yml ps

echo "==> 7. Kiểm tra 20 dòng log mới nhất của Backend:"
docker logs --tail 20 csv-backend || true

echo "=========================================================="
echo "✅ HOÀN TẤT TRIỂN KHAI HẠ TẦNG PRODUCTON!"
echo "=========================================================="
