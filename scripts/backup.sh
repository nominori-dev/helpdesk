#!/usr/bin/env bash
# Consistent SQL dump of the production database while it keeps running.
#
#   scripts/backup.sh               # -> backups/helpdesk-YYYYmmdd-HHMMSS.sql.gz, keeps the newest 14
#   KEEP=30 scripts/backup.sh       # keep more
#   BACKUP_DIR=/mnt/backups scripts/backup.sh
#
# Run it from cron, e.g.  15 3 * * *  cd /opt/helpdesk && scripts/backup.sh >> backups/backup.log 2>&1
# Also keep a copy of .env (HELPDESK_SECRET_KEY) somewhere safe: dumps hold encrypted secrets that need it.
set -euo pipefail
cd "$(dirname "$0")/.."

dir="${BACKUP_DIR:-backups}"
keep="${KEEP:-14}"
mkdir -p "$dir"
file="$dir/helpdesk-$(date +%Y%m%d-%H%M%S).sql.gz"
tmp="$file.partial"
trap 'rm -f "$tmp"' EXIT

docker compose exec -T mysql sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces --set-gtid-purged=OFF "$MYSQL_DATABASE"' \
  | gzip -9 > "$tmp"
gzip -t "$tmp"
mv "$tmp" "$file"
chmod 600 "$file"
echo "backup: $file ($(du -h "$file" | cut -f1))"

ls -1t "$dir"/helpdesk-*.sql.gz | tail -n +"$((keep + 1))" | while read -r old; do rm -f "$old"; echo "backup: removed $old"; done
