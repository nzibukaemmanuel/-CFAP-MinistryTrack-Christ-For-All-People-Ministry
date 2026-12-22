#!/usr/bin/env bash
# Installs (or replaces) a nightly backup in the current user's crontab. Run once on the server, from anywhere:
#   ./ops/install-backup-schedule.sh            # every night at 02:00
#   BACKUP_TIME="30 3" ./ops/install-backup-schedule.sh   # 03:30 instead (minute hour)
# Output goes to backups/backup.log. Check it is working with ./ops/check-backup.sh
set -euo pipefail
cd "$(dirname "$0")/.."
command -v crontab >/dev/null || { echo "crontab is not available on this machine; schedule backups/backup.sh with your system's scheduler instead." >&2; exit 1; }
root="$(pwd)"
when="${BACKUP_TIME:-0 2}"
line="${when} * * * cd ${root} && ./backups/backup.sh >> backups/backup.log 2>&1 # ministrytrack-backup"
( crontab -l 2>/dev/null | grep -v '# ministrytrack-backup' || true; echo "$line" ) | crontab -
echo "Installed: $line"
