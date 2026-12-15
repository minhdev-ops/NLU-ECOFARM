#!/usr/bin/env bash
# Kiem tra backup: restore dump moi nhat vao Postgres tam roi dem bang/users.
# Chay weekly (cron). Exit != 0 neu restore hong hoac schema thieu bang.
set -euo pipefail
DIR=/root/ecofarm-backup
LATEST=$(ls -t "$DIR"/ecofarm_db-*.dump | head -1)
C=ecofarm-restore-verify

docker rm -f "$C" >/dev/null 2>&1 || true
docker run -d --name "$C" -e POSTGRES_PASSWORD=x postgres:16-alpine >/dev/null
trap 'docker rm -f "$C" >/dev/null 2>&1 || true' EXIT
for _ in $(seq 1 30); do docker exec "$C" pg_isready -U postgres >/dev/null 2>&1 && break; sleep 1; done

docker exec "$C" createdb -U postgres ecofarm_db
docker exec -i "$C" pg_restore -U postgres -d ecofarm_db --no-owner --no-acl < "$LATEST" >/dev/null 2>&1 || true

T=$(docker exec "$C" psql -U postgres -d ecofarm_db -tAc "select count(*) from pg_tables where schemaname='public'")
U=$(docker exec "$C" psql -U postgres -d ecofarm_db -tAc "select count(*) from users")
echo "[$(date -Is)] verify $LATEST -> tables=$T users=$U"
[ "$T" -ge 24 ] && [ "$U" -ge 1 ]
