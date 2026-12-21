#!/usr/bin/env bash
# Writes a compressed, timestamped PostgreSQL dump to ./backups and prunes dumps older than KEEP_DAYS (default 30).
# Run from the repository root:  ./backups/backup.sh   (schedule with cron, e.g. 0 2 * * *)
set -euo pipefail
cd "$(dirname "$0")/.."
[ -f .env ] && set -a && . ./.env && set +a
KEEP_DAYS="${KEEP_DAYS:-30}"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
out="backups/ministrytrack-${stamp}.sql.gz"
docker compose exec -T db pg_dump -U "${DB_USERNAME:-ministrytrack}" -d "${DB_NAME:-ministrytrack}" --no-owner | gzip > "$out"
[ -s "$out" ] || { echo "backup is empty, removing" >&2; rm -f "$out"; exit 1; }
find backups -name 'ministrytrack-*.sql.gz' -mtime +"$KEEP_DAYS" -delete
echo "wrote $out"
