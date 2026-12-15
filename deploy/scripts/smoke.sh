#!/usr/bin/env bash
# Smoke test cho stack đã deploy: đi qua nginx (Host thật) rồi vào WildFly + Postgres.
# Chạy trên server:  bash /opt/ecofarm/scripts/smoke.sh
# Chạy từ máy khác:   SMOKE_ORIGIN=<ip> SMOKE_HOST=ecofarm.aguphy.id.vn bash smoke.sh
set -uo pipefail

SMOKE_HOST="${SMOKE_HOST:-ecofarm.aguphy.id.vn}"
SMOKE_ORIGIN="${SMOKE_ORIGIN:-127.0.0.1}"
SMOKE_EMAIL="${SMOKE_EMAIL:-systemadmin@gmail.com}"
SMOKE_PASSWORD="${SMOKE_PASSWORD:-admin123}"
BASE="https://${SMOKE_HOST}"

JAR="$(mktemp)"; BODY="$(mktemp)"
trap 'rm -f "$JAR" "$BODY"' EXIT
PASS=0; FAIL=0; SOFT=0

# Mã QR để test tra cứu công khai. Lấy từ DB vì in tem có thể đổi mã cũ sang mã mới.
CODE="${SMOKE_CODE:-}"
if [ -z "$CODE" ] && command -v docker >/dev/null 2>&1; then
  CODE="$(docker exec ecofarm-db psql -U postgres -d ecofarm_db -t -A \
          -c "select code from qr_codes order by id limit 1" 2>/dev/null | tr -d '[:space:]')"
fi
if [ -z "$CODE" ]; then
  echo "Khong tim thay ma QR nao trong DB; dat SMOKE_CODE de chay tiep." >&2
  exit 2
fi
echo "QR code dung cho test: ${CODE}"
echo

call() {
  local name="$1" method="$2" path="$3" expect="${4:-200}" data="${5:-}"
  local args=(-s -k --resolve "${SMOKE_HOST}:443:${SMOKE_ORIGIN}"
              -b "$JAR" -c "$JAR" -o "$BODY" -w '%{http_code}' -X "$method")
  [ -n "$data" ] && args+=(-H 'Content-Type: application/json' -d "$data")
  local code; code="$(curl "${args[@]}" "${BASE}${path}")"
  if [ "$code" = "$expect" ]; then
    PASS=$((PASS+1)); printf '  OK   %-3s %-40s %s\n' "$code" "$name" "$path"
  elif [ "$expect" = "any" ]; then
    SOFT=$((SOFT+1)); printf '  ..   %-3s %-40s %s\n' "$code" "$name" "$path"
  else
    FAIL=$((FAIL+1)); printf '  FAIL %-3s %-40s %s\n' "$code" "$name" "$path"
    printf '       -> %s\n' "$(tr -d '\n' < "$BODY" | head -c 220)"
  fi
}

echo "== Frontend tinh =="
call "SPA index"        GET "/"                      200
call "SPA fallback"     GET "/dashboard"             200
call "SPA trace page"   GET "/t/${CODE}"     200

echo
echo "== Auth =="
call "login"            POST "/api/v1/auths/login"   200 "{\"email\":\"${SMOKE_EMAIL}\",\"password\":\"${SMOKE_PASSWORD}\"}"
call "profile"          GET  "/api/v1/auths/profile" 200
call "refresh-token"    POST "/api/v1/auths/refresh-token" 200

echo
echo "== Catalog =="
call "users"            GET  "/api/v1/users"                     200
call "greenhouses"      GET  "/api/v1/greenhouses"               200
call "greenhouse stats" GET  "/api/v1/greenhouses/statistics"    200
call "greenhouse #1"    GET  "/api/v1/greenhouses/1"             200
call "varieties"        GET  "/api/v1/varieties"                 200
call "variety stats"    GET  "/api/v1/varieties/statistics"      200
call "variety #1"       GET  "/api/v1/varieties/1"               200
call "certificates"     GET  "/api/v1/certificates"              200
call "cert stats"       GET  "/api/v1/certificates/statistics"   200

echo
echo "== Batch / Event / Task =="
call "batch list"       GET  "/api/v1/batches?page=0&size=5"     200
call "batch #1"         GET  "/api/v1/batches/1"                 200
call "batch workers"    GET  "/api/v1/batches/1/workers"         200
call "batch events"     GET  "/api/v1/batches/1/events"          200
call "batch tasks"      GET  "/api/v1/batches/1/tasks"           403
call "batch qc"         GET  "/api/v1/batches/1/qc"              200
call "event list"       GET  "/api/v1/events?page=0&size=5"      200
call "review count"     GET  "/api/v1/events/review-count"       200
call "event #1"         GET  "/api/v1/events/1"                  200

echo
echo "== Packaging =="
call "qr list"          GET  "/api/v1/batches/1/qr"                          any
call "qr label csv"     GET  "/api/v1/batches/1/qr/label?format=csv"         200
call "activate lai"     POST "/api/v1/batches/1/activate"                    409 '{"unitCount":10}'

echo
echo "== Blockchain / Verification =="
call "anchors"          GET  "/api/v1/block-chain/admin/anchors?page=0&size=5"       200
call "reconciliation"   GET  "/api/v1/block-chain/admin/reconciliation?page=0&size=5" 200
call "anchor status"    GET  "/api/v1/block-chain/batches/1/anchor-status"            200
call "proof bundle"     GET  "/api/v1/block-chain/batches/1/proof-bundle"             200
call "trace public"     GET  "/api/v1/block-chain/public/trace/${CODE}"       200
call "trace verify"     POST "/api/v1/block-chain/public/trace/${CODE}/verify" 200
call "ver proof"        GET  "/api/v1/ver/proof-bundle/${CODE}"               200
call "public trace"     GET  "/public/trace/${CODE}"                          200
call "public verify"    POST "/public/trace/${CODE}/verify"                   200
call "qr keys"          GET  "/public/qr/keys"                                        200
call "polygon status"   GET  "/api/v1/block-chain/admin/polygon/status"               any

echo
echo "== Auth ket thuc =="
call "logout"           POST "/api/v1/auths/logout"  200
call "profile sau out"  GET  "/api/v1/auths/profile" 400

echo
echo "=============================================="
printf 'PASS=%d  FAIL=%d  (soft=%d)\n' "$PASS" "$FAIL" "$SOFT"
[ "$FAIL" -eq 0 ] || exit 1
