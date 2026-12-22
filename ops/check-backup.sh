#!/usr/bin/env bash
# Exits 0 when the newest database AND files backups are recent (default: under 26 hours old), otherwise prints why and exits 1.
# Use it in monitoring, or by hand:  ./ops/check-backup.sh   (MAX_AGE_HOURS=50 ./ops/check-backup.sh)
set -uo pipefail
cd "$(dirname "$0")/.."
max=$(( ${MAX_AGE_HOURS:-26} * 3600 )); now=$(date +%s); bad=0
for pattern in 'ministrytrack-2*.sql.gz' 'ministrytrack-files-*.tar.gz'; do
  newest="$(ls -1t backups/$pattern 2>/dev/null | head -1 || true)"
  if [ -z "$newest" ]; then echo "MISSING: no backup matching $pattern"; bad=1; continue; fi
  age=$(( now - $(date -r "$newest" +%s) ))
  if [ "$age" -gt "$max" ] || [ ! -s "$newest" ]; then echo "STALE or empty: $newest ($((age/3600)) hours old)"; bad=1
  else echo "OK: $newest ($((age/3600)) hours old)"; fi
done
exit $bad
