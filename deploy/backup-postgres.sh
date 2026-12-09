#!/usr/bin/env bash
# Backup PostgreSQL (container csv-postgres) nén gzip và đẩy lên AWS S3.
# Dùng cho cron hằng đêm (23:55 ICT) và trước mỗi lần deploy / stop EC2.
set -euo pipefail

APP_DIR="/opt/csv"
ENV_FILE="${APP_DIR}/.env.prod"
AWS_REGION="${AWS_REGION:-ap-southeast-1}"

if [ ! -f "${ENV_FILE}" ]; then
  echo "⚠️  Không tìm thấy ${ENV_FILE}, bỏ qua backup."
  exit 0
fi

# Đọc chỉ 3 biến cần thiết mà không eval toàn bộ file env
get_env() {
  grep -E "^${1}=" "${ENV_FILE}" | head -n 1 | cut -d '=' -f2-
}

DB_NAME="$(get_env DB_NAME)"
DB_USER="$(get_env DB_USER)"
BACKUP_S3_BUCKET="$(get_env BACKUP_S3_BUCKET)"

DB_NAME="${DB_NAME:-cho_sinh_vien}"
DB_USER="${DB_USER:-csv_user}"

if [ -z "${BACKUP_S3_BUCKET}" ]; then
  echo "⚠️  Thiếu BACKUP_S3_BUCKET trong ${ENV_FILE}, bỏ qua backup."
  exit 0
fi

if ! docker ps --format '{{.Names}}' | grep -qx 'csv-postgres'; then
  echo "⚠️  Container csv-postgres không chạy, bỏ qua backup."
  exit 0
fi

TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"
TMP_FILE="/tmp/csv-db-${TIMESTAMP}.sql.gz"
trap 'rm -f "${TMP_FILE}"' EXIT

echo "==> Đang dump PostgreSQL (${DB_NAME})..."
docker exec csv-postgres pg_dump -U "${DB_USER}" -d "${DB_NAME}" --no-owner --no-acl \
  | gzip -9 > "${TMP_FILE}"

SIZE_BYTES="$(stat -c%s "${TMP_FILE}")"
if [ "${SIZE_BYTES}" -lt 100 ]; then
  echo "❌ File backup quá nhỏ (${SIZE_BYTES} bytes), hủy upload."
  exit 1
fi

S3_URI="s3://${BACKUP_S3_BUCKET}/postgres/csv-db-${TIMESTAMP}.sql.gz"
aws s3 cp "${TMP_FILE}" "${S3_URI}" --region "${AWS_REGION}" --only-show-errors
echo "✅ Đã upload backup (${SIZE_BYTES} bytes) lên ${S3_URI}"
