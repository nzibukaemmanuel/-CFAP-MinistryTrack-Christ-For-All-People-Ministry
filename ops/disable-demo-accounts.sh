#!/usr/bin/env bash
# Disables every demo/test account (emails ending @demo.cfap.test or @example.org except the one you keep) so they can no longer sign in.
# Accounts are disabled, never deleted: their history stays in the audit log.
# Usage: ./ops/disable-demo-accounts.sh [email-to-keep]     e.g. ./ops/disable-demo-accounts.sh admin@yourchurch.org
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
[ -f .env ] && set -a && . ./.env && set +a
keep="${1:-}"
[ -n "$keep" ] || { echo "Give the email of the real administrator to keep (create it first under Users)." >&2; exit 1; }
n=$(docker compose exec -T db psql -U "${DB_USERNAME:-ministrytrack}" -d "${DB_NAME:-ministrytrack}" -tAc \
 "select count(*) from users where lower(email) = lower('${keep//\'/}') and enabled = true")
[ "$n" = "1" ] || { echo "No enabled user '$keep' found. Create and test that account first." >&2; exit 1; }
docker compose exec -T db psql -U "${DB_USERNAME:-ministrytrack}" -d "${DB_NAME:-ministrytrack}" -c \
 "update users set enabled = false where enabled = true and lower(email) <> lower('${keep//\'/}') and (email ilike '%@demo.cfap.test' or email ilike '%@example.org')"
