#!/usr/bin/env bash
# Backup DB ecofarm (+ upload anh minh chung). Chay tren VPS qua cron.
# Dump custom format (pg_restore duoc), checksum sha256, upload off-site neu co rclone remote 'r2'.
set -euo pipefail
TS=$(date +%F-%H%M)
DIR=/root/ecofarm-backup
DB=ecofarm_db
UP=/data/coolify/applications/pvouzcheuxrtljw8t86kz3n7/backend/uploads
mkdir -p "$DIR"

docker exec ecofarm-db pg_dump -U postgres --no-owner --no-acl -Fc -d "$DB" > "$DIR/$DB-$TS.dump"
( cd "$DIR" && sha256sum "$DB-$TS.dump" > "$DB-$TS.dump.sha256" )

if [ -n "$(ls -A "$UP" 2>/dev/null || true)" ]; then
  tar -czf "$DIR/uploads-$TS.tar.gz" -C "$UP" .
fi

# Off-site: chi chay khi da cau hinh remote r2 (rclone config)
if rclone listremotes 2>/dev/null | grep -qx 'r2:'; then
  rclone copy "$DIR" "r2:ecofarm-backups/$(date +%F)/" --include "*-$TS.*" --s3-no-check-bucket
fi

# Retention: 14 ngay
find "$DIR" -name "$DB-*.dump" -mtime +14 -delete
find "$DIR" -name "$DB-*.dump.sha256" -mtime +14 -delete
find "$DIR" -name 'uploads-*.tar.gz' -mtime +14 -delete

echo "[$(date -Is)] backup ok: $DIR/$DB-$TS.dump ($(du -h "$DIR/$DB-$TS.dump" | cut -f1))"
