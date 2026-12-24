#!/usr/bin/env bash
# Takes one order from placing to delivery with the test logins of the README.
#
#   PAYMENT_WEBHOOK_SECRET=... scripts/demo.sh [URL]      default http://localhost:8080
#
# Needs curl, jq and openssl, and the accounts from scripts/add-demo.sql.
set -euo pipefail
url=${1:-http://localhost:8080}
: "${PAYMENT_WEBHOOK_SECRET:?Set it to the value the backend uses.}"
outlet=00000000-0000-4000-8000-000000000002
rider=00000000-0000-4000-8000-000000000004
stream=$(mktemp)
listener=
trap '[ -z "$listener" ] || kill "$listener" 2>/dev/null || true; rm -f "$stream"' EXIT

# post TOKEN PATH BODY [curl options]
post() { curl -sS --fail-with-body -X POST "$url$2" -H "Authorization: Bearer $1" -H 'Content-Type: application/json' -d "$3" "${@:4}"; }
login() {
  curl -sS --fail-with-body "$url/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1@demo.example\",\"password\":\"tomato-demo\"}" | jq -r .token
}
# until_found WHAT COMMAND...   repeats the command for up to 40 seconds, until it prints something
until_found() {
  local what=$1 found; shift
  for _ in $(seq 40); do
    found=$("$@" || true)
    [ -z "$found" ] || { echo "$found"; return; }
    sleep 1
  done
  echo "No $what within 40 seconds." >&2; return 1
}

customer_token=$(login customer); staff_token=$(login staff); rider_token=$(login rider)
echo "Logged in as customer, staff and rider"

order=$(post "$customer_token" /api/orders "{\"restaurant_id\":\"$outlet\",\"items\":[{\"name\":\"Thali\",\"price\":180,\"quantity\":2}],\"dropoff\":{\"lat\":12.98,\"lng\":77.6}}" \
  -H "Idempotency-Key: demo-$(openssl rand -hex 8)" | jq -r .id)
echo "Placed order $order"
curl -sSN "$url/api/orders/$order/track" -H "Authorization: Bearer $customer_token" > "$stream" &
listener=$!

event="{\"id\":\"evt_$(openssl rand -hex 8)\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"$order\",\"amount\":360}}"
now=$(date +%s)
signature=$(printf '%s.%s' "$now" "$event" | openssl dgst -sha256 -hmac "$PAYMENT_WEBHOOK_SECRET" | sed 's/.* //')
curl -sS --fail-with-body "$url/api/payments/webhook" -H 'Content-Type: application/json' \
  -H "X-Signature: t=$now,v1=$signature" -d "$event" > /dev/null
echo "Paid with a signed webhook"

post "$rider_token" "/api/riders/$rider/location" '{"lat":12.9734,"lng":77.5946}' > /dev/null
post "$staff_token" "/api/orders/$order/status" '{"status":"ACCEPTED"}' > /dev/null
post "$staff_token" "/api/orders/$order/status" '{"status":"READY"}' > /dev/null
echo "Accepted by the outlet, food is ready"

offer_id() {
  curl -sS "$url/api/riders/$rider/offers" -H "Authorization: Bearer $rider_token" |
    jq -r --arg order "$order" '.. | objects | select(.order_id? == $order) | (.offer_id // .id)' | head -1
}
offer=$(until_found offer offer_id)
post "$rider_token" "/api/riders/$rider/offers/$offer/accept" '{}' > /dev/null
echo "Offered to the rider, who accepted"

post "$rider_token" "/api/orders/$order/status" '{"status":"PICKED_UP"}' > /dev/null
code() { sed -n 's/^data:.*"otp" *: *"\([0-9]*\)".*/\1/p' "$stream" | tail -1; }
otp=$(until_found "delivery code" code)
echo "Picked up, the customer received a delivery code on the live stream"
post "$rider_token" "/api/orders/$order/deliver" "{\"otp\":\"$otp\"}" | jq -r '"Final status: " + .status'
echo "Events on the live stream: $(sed -n 's/^event: *//p' "$stream" | sort | uniq -c | xargs)"
