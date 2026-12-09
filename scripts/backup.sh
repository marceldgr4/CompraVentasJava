#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ -f ".env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source ".env"
  set +a
fi

DB_NAME="${DB_NAME:-compraventa}"
DB_USERNAME="${DB_USERNAME:-compraventa_admin}"
BACKUP_DIR="${ROOT_DIR}/backups"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
OUT_FILE="${BACKUP_DIR}/compraventa_${TIMESTAMP}.dump"

mkdir -p "$BACKUP_DIR"

echo "Generando copia de seguridad de PostgreSQL (${DB_NAME})..."
docker compose exec -T postgres pg_dump \
  -U "$DB_USERNAME" \
  -d "$DB_NAME" \
  -F c \
  -Z 9 > "$OUT_FILE"

if [[ ! -s "$OUT_FILE" ]]; then
  echo "Error: el archivo de backup está vacío: $OUT_FILE" >&2
  rm -f "$OUT_FILE"
  exit 1
fi

echo "Verificando integridad del backup..."
docker compose exec -T postgres pg_restore --list < "$OUT_FILE" >/dev/null

echo "✔ Copia de seguridad creada y verificada: $OUT_FILE"
