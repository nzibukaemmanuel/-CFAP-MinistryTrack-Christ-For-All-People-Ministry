#!/usr/bin/env bash
# Restores a database dump (and, if given, the matching files archive) produced by backup.sh. DESTRUCTIVE: replaces current data.
# Usage: ./backups/restore.sh backups/ministrytrack-<timestamp>.sql.gz [backups/ministrytrack-files-<timestamp>.tar.gz]
# To rehearse without touching live data, set RESTORE_DB=scratch_check: the dump is loaded into that throw-away database only.
set -euo pipefail
export MSYS_NO_PATHCONV=1   # keeps Git Bash on Windows from rewriting container paths
cd "$(dirname "$0")/.."
file="${1:?usage: restore.sh <dump.sql.gz> [files.tar.gz]}"
files="${2:-}"
[ -f "$file" ] || { echo "no such file: $file" >&2; exit 1; }
[ -z "$files" ] || [ -f "$files" ] || { echo "no such file: $files" >&2; exit 1; }
[ -f .env ] && set -a && . ./.env && set +a
user="${DB_USERNAME:-ministrytrack}"
if [ -n "${RESTORE_DB:-}" ]; then
  [ "$RESTORE_DB" != "${DB_NAME:-ministrytrack}" ] || { echo "RESTORE_DB must differ from the live database" >&2; exit 1; }
  docker compose exec -T db psql -U "$user" -d postgres -c "DROP DATABASE IF EXISTS ${RESTORE_DB}" -c "CREATE DATABASE ${RESTORE_DB} OWNER ${user}"
  gunzip -c "$file" | docker compose exec -T db psql -U "$user" -d "$RESTORE_DB" -v ON_ERROR_STOP=1 -q
  echo "rehearsal restore loaded into '${RESTORE_DB}' (live data untouched). Drop it with: DROP DATABASE ${RESTORE_DB}"
  exit 0
fi
read -r -p "This REPLACES all data in '${DB_NAME:-ministrytrack}'. Type RESTORE to continue: " answer
[ "$answer" = "RESTORE" ] || { echo "aborted"; exit 1; }
docker compose stop backend
docker compose exec -T db psql -U "$user" -d postgres -c "DROP DATABASE IF EXISTS ${DB_NAME:-ministrytrack}" -c "CREATE DATABASE ${DB_NAME:-ministrytrack} OWNER ${user}"
gunzip -c "$file" | docker compose exec -T db psql -U "$user" -d "${DB_NAME:-ministrytrack}" -v ON_ERROR_STOP=1 -q
docker compose start backend
if [ -n "$files" ]; then
  docker compose exec -T backend sh -c 'cd /data/uploads && tar -xzf - ' < "$files"
  echo "restored files from $files"
fi
echo "restored $file"
