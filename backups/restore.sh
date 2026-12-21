#!/usr/bin/env bash
# Restores a dump produced by backup.sh into the running database. DESTRUCTIVE: replaces current data.
# Usage: ./backups/restore.sh backups/ministrytrack-<timestamp>.sql.gz
set -euo pipefail
cd "$(dirname "$0")/.."
file="${1:?usage: restore.sh <dump.sql.gz>}"
[ -f "$file" ] || { echo "no such file: $file" >&2; exit 1; }
[ -f .env ] && set -a && . ./.env && set +a
read -r -p "This REPLACES all data in '${DB_NAME:-ministrytrack}'. Type RESTORE to continue: " answer
[ "$answer" = "RESTORE" ] || { echo "aborted"; exit 1; }
docker compose stop backend
docker compose exec -T db psql -U "${DB_USERNAME:-ministrytrack}" -d postgres -c "DROP DATABASE IF EXISTS ${DB_NAME:-ministrytrack}" -c "CREATE DATABASE ${DB_NAME:-ministrytrack} OWNER ${DB_USERNAME:-ministrytrack}"
gunzip -c "$file" | docker compose exec -T db psql -U "${DB_USERNAME:-ministrytrack}" -d "${DB_NAME:-ministrytrack}" -v ON_ERROR_STOP=1 -q
docker compose start backend
echo "restored $file"
