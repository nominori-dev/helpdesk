#!/usr/bin/env bash
# Replaces the production database with a dump made by scripts/backup.sh. The backend is stopped meanwhile.
#
#   scripts/restore.sh backups/helpdesk-20261211-031500.sql.gz
#
# The dump must come from an installation with the same HELPDESK_SECRET_KEY, or stored connection secrets
# cannot be decrypted. Flyway migrates the restored schema when the backend starts again.
set -euo pipefail
cd "$(dirname "$0")/.."

dump="${1:?usage: scripts/restore.sh <backup.sql.gz>}"
[[ -f "$dump" ]] || { echo "restore: no such file: $dump" >&2; exit 1; }
gzip -t "$dump"

if [[ "${YES:-}" != "1" ]]; then
  read -r -p "This deletes the current helpdesk database and loads $dump. Type 'restore' to continue: " answer
  [[ "$answer" == "restore" ]] || { echo "restore: cancelled"; exit 1; }
fi

docker compose stop frontend backend
docker compose exec -T mysql sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -e "DROP DATABASE IF EXISTS \`$MYSQL_DATABASE\`; CREATE DATABASE \`$MYSQL_DATABASE\`;"'
gunzip -c "$dump" | docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot "$MYSQL_DATABASE"'
docker compose up -d backend frontend
echo "restore: loaded $dump; backend and frontend are starting"
