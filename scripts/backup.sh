#!/usr/bin/env bash
# Backup manual do Collector Inventory: pg_dump + volume do MinIO.
# Uso: ./scripts/backup.sh [diretorio_destino]
# Para um backup consistente, pare os escritores (front/back), mantendo db/storage de pé:
#   docker compose stop front back
# Depois suba de novo com: docker compose up -d
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="${1:-$ROOT/backups}"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$DEST"
DEST="$(cd "$DEST" && pwd)"

cd "$ROOT"
if [ ! -f .env ]; then
  echo "Crie .env a partir de .env.example antes do backup." >&2
  exit 1
fi

# shellcheck disable=SC1091
set -a
. ./.env
set +a

PROJECT="collector_inventory"
DB_VOLUME="${PROJECT}_pgdata"
MINIO_VOLUME="${PROJECT}_minio_data"

echo "Gerando dump do PostgreSQL em $DEST/pg-$STAMP.sql.gz ..."
docker compose exec -T db pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" | gzip > "$DEST/pg-$STAMP.sql.gz"

echo "Arquivando volume do MinIO em $DEST/minio-$STAMP.tar.gz ..."
docker run --rm \
  -v "$MINIO_VOLUME:/data:ro" \
  -v "$DEST:/backup" \
  alpine:3.21 \
  tar -czf "/backup/minio-$STAMP.tar.gz" -C /data .

echo "Backup concluído:"
echo "  $DEST/pg-$STAMP.sql.gz"
echo "  $DEST/minio-$STAMP.tar.gz"
echo "Nota: o dump e o volume devem ser restaurados em conjunto para evitar divergência entre metadados e imagens."
