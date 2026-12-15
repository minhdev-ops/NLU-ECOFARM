#!/usr/bin/env bash
# Query DB cua Coolify. Ten container khac nhau tuy may: 'coolify-db' hoac '<ten-server>-coolify-db'
# (vd aguphy-coolify-db), nen tu tim thay thay vi hardcode.
# Dung: bash deploy/scripts/coolify-sql.sh "select id,name from applications;"
set -euo pipefail
CID="$(docker ps --format '{{.Names}}' | grep -E 'coolify-db$' | head -1)"
if [ -z "$CID" ]; then
  echo "Khong thay container nao khop 'coolify-db'. Danh sach:" >&2
  docker ps --format '{{.Names}}' >&2
  exit 1
fi
exec docker exec -i "$CID" psql -U coolify -d coolify -tAc "$*"
