#!/usr/bin/env bash
# Chạy luồng demo end-to-end với app đang chạy. Dùng: scripts/smoke-test.sh [base_url]
# Tạo user/tenant mới mỗi lần chạy nên chạy lại bao nhiêu lần cũng được.
set -euo pipefail
BASE="${1:-http://localhost:8080}/api/v1"
J='Content-Type: application/json'
RUN_ID=$(date +%s)
USER="smoke$RUN_ID"
fail() { echo "FAIL: $1"; echo "$2"; exit 1; }
json() { python3 -c "import sys,json;print(json.load(sys.stdin)$1)"; }

curl -sf -XPOST "$BASE/auth/register" -H "$J" \
  -d "{\"username\":\"$USER\",\"email\":\"$USER@example.com\",\"password\":\"Smoke@1234\"}" >/dev/null \
  || fail "register" ""
TOKEN=$(curl -sf -XPOST "$BASE/auth/login" -H "$J" \
  -d "{\"usernameOrEmail\":\"$USER\",\"password\":\"Smoke@1234\"}" | json '["token"]')
A="Authorization: Bearer $TOKEN"
echo "ok   login"

TENANT=$(curl -sf -XPOST "$BASE/tenants/register" -H "$J" -H "$A" \
  -d "{\"companyName\":\"Smoke $RUN_ID\"}" | json '["tenantId"]')
H="X-Tenant-ID: $TENANT"
echo "ok   tenant $TENANT"

PRODUCT=$(curl -sf -XPOST "$BASE/products" -H "$J" -H "$A" -H "$H" \
  -d '{"sku":"SMOKE-1","productName":"Smoke product","ownPrice":1000000}' | json '["id"]')
echo "ok   product $PRODUCT"

LISTING=$(curl -sf -XPOST "$BASE/products/$PRODUCT/competitors" -H "$J" -H "$A" -H "$H" \
  -d '{"platform":"DEMO","competitorName":"Demo","productUrl":"https://demo.local/p/1","alertThresholdPercent":5}' | json '["id"]')
echo "ok   competitor listing $LISTING"

PRICE=$(curl -sf -XPOST "$BASE/price-monitor/$LISTING/run" -H "$A" -H "$H" | json '["effectivePrice"]')
echo "ok   run -> effectivePrice $PRICE"

COUNT=$(curl -sf "$BASE/price-monitor/$LISTING/history" -H "$A" -H "$H" | json '.__len__()')
[ "$COUNT" -ge 1 ] || fail "history empty" ""
echo "ok   history $COUNT snapshot(s)"

ALERTS=$(curl -sf "$BASE/alerts" -H "$A" -H "$H" | json '.__len__()')
echo "ok   alerts $ALERTS"

echo "PASS"
