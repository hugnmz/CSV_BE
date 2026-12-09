#!/usr/bin/env bash
# Deploy Backend trên EC2 qua AWS SSM với healthcheck + auto-rollback.
# Usage: /opt/csv/deploy-ec2.sh <IMAGE_TAG> <ECR_REGISTRY> [ECR_REPOSITORY]
set -euo pipefail

IMAGE_TAG="${1:?Usage: $0 <IMAGE_TAG> <ECR_REGISTRY> [ECR_REPOSITORY]}"
ECR_REGISTRY="${2:?Usage: $0 <IMAGE_TAG> <ECR_REGISTRY> [ECR_REPOSITORY]}"
ECR_REPOSITORY="${3:-csv-backend}"
AWS_REGION="${AWS_REGION:-ap-southeast-1}"
SSM_PATH="${SSM_PATH:-/csv/prod}"

APP_DIR="/opt/csv"
COMPOSE_FILE="${APP_DIR}/docker-compose.aws.yml"
ENV_FILE="${APP_DIR}/.env.prod"
LAST_GOOD_FILE="${APP_DIR}/.last-good-release"
LAST_GOOD_ENV="${APP_DIR}/.env.prod.last-good"
HEALTH_URL="http://127.0.0.1:8089/actuator/health"

cd "${APP_DIR}"

echo "==> [1/6] Kéo cấu hình & secrets mới nhất từ AWS SSM Parameter Store (${SSM_PATH})"
umask 077
aws ssm get-parameters-by-path \
  --region "${AWS_REGION}" \
  --path "${SSM_PATH}" \
  --with-decryption \
  --output json \
  | jq -r '.Parameters[] | "\(.Name | split("/") | last)=\(.Value)"' \
  | sort > "${ENV_FILE}.tmp"

if [ ! -s "${ENV_FILE}.tmp" ]; then
  echo "❌ Không lấy được tham số nào từ SSM ${SSM_PATH}"
  rm -f "${ENV_FILE}.tmp"
  exit 1
fi
chmod 600 "${ENV_FILE}.tmp"
mv "${ENV_FILE}.tmp" "${ENV_FILE}"
echo "    Đã đồng bộ $(wc -l < "${ENV_FILE}") biến vào ${ENV_FILE} (chmod 600)"

echo "==> [2/6] Backup PostgreSQL trước khi deploy (nếu DB đang chạy)"
if docker ps --format '{{.Names}}' | grep -qx 'csv-postgres'; then
  "${APP_DIR}/backup-postgres.sh" || echo "⚠️ Backup trước deploy gặp lỗi (không chặn deploy, kiểm tra lại S3 backup)"
else
  echo "    Postgres chưa chạy (lần deploy đầu tiên), bỏ qua pre-deploy backup."
fi

echo "==> [3/6] Đăng nhập Amazon ECR (${ECR_REGISTRY})"
aws ecr get-login-password --region "${AWS_REGION}" \
  | docker login --username AWS --password-stdin "${ECR_REGISTRY}" >/dev/null

PREVIOUS_TAG=""
if [ -f "${LAST_GOOD_FILE}" ]; then
  PREVIOUS_TAG="$(tr -d '[:space:]' < "${LAST_GOOD_FILE}")"
fi
echo "    Bản đang chạy trước đó: ${PREVIOUS_TAG:-<chưa có>}"
echo "    Bản sắp deploy:         ${IMAGE_TAG}"

export ECR_REGISTRY ECR_REPOSITORY IMAGE_TAG

echo "==> [4/6] Đảm bảo các dịch vụ hạ tầng đang chạy"
docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" up -d \
  postgres redis elasticsearch rabbitmq clamav

echo "==> [5/6] Kéo image mới và khởi động lại Backend"
docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" pull backend
docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" up -d --no-deps backend

echo "==> [6/6] Chờ Backend healthcheck (${HEALTH_URL}, tối đa 90s)"
HEALTHY=0
for i in $(seq 1 30); do
  if curl -fsS --max-time 3 "${HEALTH_URL}" >/dev/null 2>&1; then
    HEALTHY=1
    echo "✅ Backend healthy sau $((i * 3))s!"
    break
  fi
  sleep 3
done

if [ "${HEALTHY}" -ne 1 ]; then
  echo "❌ Backend KHÔNG healthy sau 90s! 50 dòng log gần nhất:"
  docker logs --tail 50 csv-backend || true

  if [ -n "${PREVIOUS_TAG}" ] && [ "${PREVIOUS_TAG}" != "${IMAGE_TAG}" ]; then
    echo "↩️  Đang tự động rollback về bản ổn định: ${PREVIOUS_TAG}"
    if [ -s "${LAST_GOOD_ENV}" ]; then
      echo "↩️  Khôi phục .env.prod từ bản ổn định gần nhất (.env.prod.last-good)"
      cp -p "${LAST_GOOD_ENV}" "${ENV_FILE}.rollback"
      chmod 600 "${ENV_FILE}.rollback"
      mv "${ENV_FILE}.rollback" "${ENV_FILE}"
    fi
    export IMAGE_TAG="${PREVIOUS_TAG}"
    docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" up -d --no-deps backend
    for j in $(seq 1 25); do
      if curl -fsS --max-time 3 "${HEALTH_URL}" >/dev/null 2>&1; then
        echo "✅ Rollback thành công về ${PREVIOUS_TAG}!"
        echo "ℹ️  Nếu bản mới đã chạy Flyway migration không tương thích ngược, dùng /opt/csv/restore-postgres.sh <s3-key> --confirm để khôi phục DB từ S3."
        exit 1
      fi
      sleep 3
    done
    echo "❌ Rollback cũng không healthy — cần kiểm tra thủ công qua SSM Session Manager!"
    echo "ℹ️  Nếu lỗi do Flyway schema migration, dùng /opt/csv/restore-postgres.sh <s3-key> --confirm để khôi phục snapshot DB trước deploy."
  else
    echo "⚠️  Không có bản ổn định trước đó để rollback."
  fi
  exit 1
fi

echo "${IMAGE_TAG}" > "${LAST_GOOD_FILE}"
cp -p "${ENV_FILE}" "${LAST_GOOD_ENV}.tmp"
chmod 600 "${LAST_GOOD_ENV}.tmp"
mv "${LAST_GOOD_ENV}.tmp" "${LAST_GOOD_ENV}"
echo "==> Đảm bảo Caddy reverse proxy đang chạy"
docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" up -d --no-deps caddy
echo "==> Dọn dẹp Docker image cũ (>24h)"
docker image prune -f --filter "until=24h" >/dev/null || true
echo "✅ Deploy hoàn tất: ${ECR_REPOSITORY}:${IMAGE_TAG}"
