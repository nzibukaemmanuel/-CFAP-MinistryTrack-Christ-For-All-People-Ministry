#!/usr/bin/env bash
# Writes two timestamped files to ./backups: the PostgreSQL dump and the uploaded files (documents, portal photos, videos and files).
# Both are needed for a full restore. Old backups beyond KEEP_DAYS (default 30) are pruned.
# Run from the repository root:  ./backups/backup.sh   (schedule with cron, e.g. 0 2 * * *)
set -euo pipefail
export MSYS_NO_PATHCONV=1   # keeps Git Bash on Windows from rewriting container paths
cd "$(dirname "$0")/.."
[ -f .env ] && set -a && . ./.env && set +a
KEEP_DAYS="${KEEP_DAYS:-30}"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
out="backups/ministrytrack-${stamp}.sql.gz"
files="backups/ministrytrack-files-${stamp}.tar.gz"
docker compose exec -T db pg_dump -U "${DB_USERNAME:-ministrytrack}" -d "${DB_NAME:-ministrytrack}" --no-owner | gzip > "$out"
[ -s "$out" ] || { echo "database backup is empty, removing" >&2; rm -f "$out"; exit 1; }
docker compose exec -T backend tar -C /data/uploads -czf - . > "$files"
[ -s "$files" ] || { echo "files backup is empty, removing" >&2; rm -f "$files"; exit 1; }
find backups \( -name 'ministrytrack-*.sql.gz' -o -name 'ministrytrack-files-*.tar.gz' \) -mtime +"$KEEP_DAYS" -delete
echo "wrote $out"
echo "wrote $files"
