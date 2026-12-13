#!/usr/bin/env bash
# End-to-end check of a running Payment Service.
#   ./scripts/smoke-test.sh                         # http://localhost:8084
#   ./scripts/smoke-test.sh http://10.40.1.25:8084  # another host
# Needs only bash and curl. Exit code 0 = everything works.
set -u
BASE="${1:-http://localhost:8084}"
RUN="$(date +%s)-$RANDOM"          # unique order ids, so the script can be re-run
PASS=0; FAIL=0
BODY=""; CODE=""; HEADERS=""

call() {  # call METHOD PATH [JSON]
  local tmp; tmp="$(mktemp)"
  if [ $# -ge 3 ]; then
    CODE=$(curl -s -o "$tmp" -D "$tmp.h" -w '%{http_code}' -X "$1" "$BASE$2" -H 'Content-Type: application/json' -d "$3")
  else
    CODE=$(curl -s -o "$tmp" -D "$tmp.h" -w '%{http_code}' -X "$1" "$BASE$2")
  fi
  BODY="$(cat "$tmp")"; HEADERS="$(cat "$tmp.h" 2>/dev/null)"; rm -f "$tmp" "$tmp.h"
}
check() {  # check "description" condition...
  local name="$1"; shift
  if "$@"; then echo "PASS  $name"; PASS=$((PASS+1)); else echo "FAIL  $name  (HTTP $CODE) $BODY"; FAIL=$((FAIL+1)); fi
}
has() { [[ "$BODY" == *"$1"* ]]; }
json_field() { sed -n "s/.*\"$1\":\"\{0,1\}\([^\",}]*\).*/\1/p" <<<"$BODY"; }

echo "Payment Service smoke test against $BASE"

call GET /actuator/health
check "service is up (GET /actuator/health)" test "$CODE" = 200
if [ "$CODE" != 200 ]; then
  echo "Cannot reach $BASE. Is the container running, and does the security group allow port 8084 from here?"
  exit 1
fi

# Same request shape the Order Service sends: UUID-style orderId, numeric customerId
ORDER_OK="smoke-$RUN-ok"
REQ="{\"orderId\":\"$ORDER_OK\",\"customerId\":5,\"amount\":250000.00,\"currency\":\"LKR\"}"
call POST /api/payments/process "$REQ"
check "payment approved (201, status SUCCESS)" eval '[ "$CODE" = 201 ] && has "\"status\":\"SUCCESS\""'
PAY_ID="$(json_field id)"

call POST /api/payments/process "$REQ"
check "retry is not charged twice (200 + Idempotent-Replay)" eval '[ "$CODE" = 200 ] && grep -qi "^Idempotent-Replay: true" <<<"$HEADERS"'

call POST /api/payments/process "{\"orderId\":\"$ORDER_OK\",\"customerId\":5,\"amount\":1.00}"
check "same order, different amount is rejected (409)" test "$CODE" = 409

call POST /api/payments/process "{\"orderId\":\"smoke-$RUN-big\",\"customerId\":5,\"amount\":1250000.00}"
check "amount over limit is declined (status FAILED)" eval '[ "$CODE" = 201 ] && has "\"status\":\"FAILED\""'

call POST /api/payments/process '{"orderId":"","amount":0}'
check "invalid request is rejected (400)" test "$CODE" = 400

call GET "/api/payments?orderId=$ORDER_OK"
check "look up by orderId" eval '[ "$CODE" = 200 ] && has "$ORDER_OK"'

call GET "/api/payments/$PAY_ID"
check "look up by id" test "$CODE" = 200

call POST "/api/payments/$PAY_ID/refund"
check "refund (status REFUNDED)" eval '[ "$CODE" = 200 ] && has "\"status\":\"REFUNDED\""'

call POST "/api/payments/$PAY_ID/refund"
check "second refund is rejected (409)" test "$CODE" = 409

call GET /actuator/prometheus
check "metrics endpoint exposes payment counters" eval '[ "$CODE" = 200 ] && has "luxeretail_payments_total"'

echo
echo "$PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
