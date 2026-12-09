#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo "Uso: $0 <ruta-al-archivo.dump>" >&2
  exit 1
fi

DUMP_FILE="$1"
if [[ ! -f "$DUMP_FILE" ]]; then
  echo "Error: no existe el archivo '$DUMP_FILE'" >&2
  exit 1
fi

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

echo "Validando archivo de respaldo '$DUMP_FILE'..."
docker compose exec -T postgres pg_restore --list < "$DUMP_FILE" >/dev/null

echo "Restaurando base de datos '${DB_NAME}' desde '$DUMP_FILE'..."
docker compose exec -T postgres pg_restore \
  -U "$DB_USERNAME" \
  -d "$DB_NAME" \
  --clean \
  --if-exists \
  --no-owner \
  < "$DUMP_FILE"

echo "✔ Restauración completada exitosamente."
