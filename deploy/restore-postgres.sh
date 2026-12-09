#!/usr/bin/env bash
# Khôi phục PostgreSQL (container csv-postgres) từ bản backup trên AWS S3.
# Chỉ chạy thủ công khi cần rollback schema DB sau sự cố migration.
# Usage: /opt/csv/restore-postgres.sh <s3-key-hoac-uri> --confirm
set -euo pipefail

APP_DIR="/opt/csv"
AWS_REGION="${AWS_REGION:-ap-southeast-1}"
COMPOSE_FILE="${APP_DIR}/docker-compose.aws.yml"

if [ -s "${APP_DIR}/.env.prod" ]; then
  ENV_FILE="${APP_DIR}/.env.prod"
elif [ -s "${APP_DIR}/.env.prod.last-good" ]; then
  ENV_FILE="${APP_DIR}/.env.prod.last-good"
else
  echo "❌ Không tìm thấy ${APP_DIR}/.env.prod hoặc .env.prod.last-good"
  exit 1
fi

get_env() {
  grep -E "^${1}=" "${ENV_FILE}" | head -n 1 | cut -d '=' -f2-
}

DB_NAME="$(get_env DB_NAME)"
DB_USER="$(get_env DB_USER)"
BACKUP_S3_BUCKET="$(get_env BACKUP_S3_BUCKET)"
DB_NAME="${DB_NAME:-cho_sinh_vien}"
DB_USER="${DB_USER:-csv_user}"

S3_TARGET="${1:-}"
CONFIRM_FLAG="${2:-}"

if [ -z "${S3_TARGET}" ] || [ "${CONFIRM_FLAG}" != "--confirm" ]; then
  echo "Usage: $0 <s3-key-hoac-s3-uri> --confirm"
  echo "Ví dụ: $0 postgres/csv-db-20261209T090000Z.sql.gz --confirm"
  if [ -n "${BACKUP_S3_BUCKET}" ]; then
    echo ""
    echo "==> 10 bản backup gần nhất trong s3://${BACKUP_S3_BUCKET}/postgres/:"
    aws s3 ls "s3://${BACKUP_S3_BUCKET}/postgres/" --region "${AWS_REGION}" | sort | tail -n 10 || true
  fi
  exit 1
fi

if [[ "${S3_TARGET}" == s3://* ]]; then
  S3_URI="${S3_TARGET}"
else
  if [ -z "${BACKUP_S3_BUCKET}" ]; then
    echo "❌ Thiếu BACKUP_S3_BUCKET trong ${ENV_FILE}"
    exit 1
  fi
  S3_URI="s3://${BACKUP_S3_BUCKET}/${S3_TARGET#/}"
fi

if ! docker ps --format '{{.Names}}' | grep -qx 'csv-postgres'; then
  echo "❌ Container csv-postgres không chạy."
  exit 1
fi

TMP_FILE="/tmp/restore-$$.sql.gz"
trap 'rm -f "${TMP_FILE}"' EXIT

echo "==> [1/5] Tải backup từ ${S3_URI}"
aws s3 cp "${S3_URI}" "${TMP_FILE}" --region "${AWS_REGION}" --only-show-errors

echo "==> [2/5] Kiểm tra tính toàn vẹn file nén (gzip -t)"
gzip -t "${TMP_FILE}"

echo "==> [3/5] Tạm dừng csv-backend để ngắt kết nối ghi vào DB"
docker stop csv-backend >/dev/null 2>&1 || true

echo "==> [4/5] Recreate database ${DB_NAME} và khôi phục dữ liệu"
docker exec csv-postgres psql -v ON_ERROR_STOP=1 -U "${DB_USER}" -d postgres -c \
  "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '${DB_NAME}' AND pid <> pg_backend_pid();" >/dev/null
docker exec csv-postgres psql -v ON_ERROR_STOP=1 -U "${DB_USER}" -d postgres -c \
  "DROP DATABASE IF EXISTS \"${DB_NAME}\";"
docker exec csv-postgres psql -v ON_ERROR_STOP=1 -U "${DB_USER}" -d postgres -c \
  "CREATE DATABASE \"${DB_NAME}\" OWNER \"${DB_USER}\";"

gunzip -c "${TMP_FILE}" | docker exec -i csv-postgres psql -v ON_ERROR_STOP=1 -U "${DB_USER}" -d "${DB_NAME}" >/dev/null

echo "==> [5/5] Khởi động lại csv-backend"
if [ -f "${APP_DIR}/.last-good-release" ] && [ -f "${COMPOSE_FILE}" ]; then
  LAST_TAG="$(tr -d '[:space:]' < "${APP_DIR}/.last-good-release")"
  if [ -n "${LAST_TAG}" ]; then
    export IMAGE_TAG="${LAST_TAG}"
    docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" up -d --no-deps backend || docker start csv-backend || true
  else
    docker start csv-backend || true
  fi
else
  docker start csv-backend || true
fi

echo "✅ Khôi phục database ${DB_NAME} từ ${S3_URI} hoàn tất!"
