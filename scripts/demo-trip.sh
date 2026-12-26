#!/usr/bin/env bash
# Shows two orders on one trip: the second one goes to the rider already heading to
# the restaurant for a customer in the same direction, although another rider is nearer.
#
#   PAYMENT_WEBHOOK_SECRET=... scripts/demo-trip.sh [URL]      default http://localhost:8080
#
# Needs curl, jq and openssl, and a backend with EVAL_ENABLED=true. Creates its own test people.
set -euo pipefail
url=${1:-http://localhost:8080}
: "${PAYMENT_WEBHOOK_SECRET:?Set it to the value the backend uses.}"

# post TOKEN PATH BODY [curl options]
post() { curl -sS --fail-with-body -X POST "$url$2" -H "Authorization: Bearer $1" -H 'Content-Type: application/json' -d "$3" "${@:4}"; }
# ping RIDER_NUMBER LATITUDE
ping() { post "${rider_token[$1]}" "/api/riders/${rider[$1]}/location" "{\"lat\":$2,\"lng\":77.59}" > /dev/null; }

actors=$(curl -sS --fail-with-body "$url/api/eval/actors" -H 'Content-Type: application/json' \
  -d '{"riders":2,"restaurants":1,"customers":2,"near":{"lat":12.97,"lng":77.59},"rider_capacity":2}')
get() { jq -r "$1" <<< "$actors"; }
rider=("$(get '.riders[0].id')" "$(get '.riders[1].id')")
rider_token=("$(get '.riders[0].token')" "$(get '.riders[1].token')")
customer_token=("$(get '.customers[0].token')" "$(get '.customers[1].token')")
restaurant=$(get '.restaurants[0].id'); staff_token=$(get '.restaurants[0].token')

# ready CUSTOMER_NUMBER LATITUDE   places, pays and cooks an order, prints its id
ready() {
  local order event now signature
  order=$(post "${customer_token[$1]}" /api/orders "{\"restaurant_id\":\"$restaurant\",\"total\":250,\"dropoff\":{\"lat\":$2,\"lng\":77.59}}" \
    -H "Idempotency-Key: trip-$(openssl rand -hex 8)" | jq -r .id)
  event="{\"id\":\"evt_$(openssl rand -hex 8)\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\"$order\",\"amount\":250}}"
  now=$(date +%s)
  signature=$(printf '%s.%s' "$now" "$event" | openssl dgst -sha256 -hmac "$PAYMENT_WEBHOOK_SECRET" | sed 's/.* //')
  curl -sS --fail-with-body "$url/api/payments/webhook" -H 'Content-Type: application/json' \
    -H "X-Signature: t=$now,v1=$signature" -d "$event" > /dev/null
  post "$staff_token" "/api/orders/$order/status" '{"status":"ACCEPTED"}' > /dev/null
  post "$staff_token" "/api/orders/$order/status" '{"status":"READY"}' > /dev/null
  echo "$order"
}
# accept ORDER   waits until one of the riders has the offer, accepts it, prints the number of the rider
accept() {
  local number offer
  for _ in $(seq 40); do
    for number in 0 1; do
      offer=$(curl -sS "$url/api/riders/${rider[$number]}/offers" -H "Authorization: Bearer ${rider_token[$number]}" |
        jq -r --arg order "$1" '.offers[] | select(.order_id == $order) | .offer_id')
      if [ -n "$offer" ]; then
        post "${rider_token[$number]}" "/api/riders/${rider[$number]}/offers/$offer/accept" '{}' > /dev/null
        echo "$number"; return
      fi
    done
    sleep 1
  done
  echo "No offer within 40 seconds." >&2; return 1
}
show() { curl -sS "$url/api/orders/$2" -H "Authorization: Bearer ${customer_token[$1]}" | jq -c '{status, rider_id, trip}'; }

ping 0 12.971; ping 1 13.020
first=$(ready 0 12.997)
one=$(accept "$first")
echo "Order 1 is for a customer 3 km north. Rider $((one + 1)) accepted it."

ping "$one" 12.957; ping $((1 - one)) 12.971
echo "Now rider $((one + 1)) is 1.4 km from the restaurant, and rider $((2 - one)) only 100 m."
second=$(ready 1 13.001)
two=$(accept "$second")
echo "Order 2 is for a customer 3.4 km north. Rider $((two + 1)) got the offer and accepted it."
echo "Order 1: $(show 0 "$first")"
echo "Order 2: $(show 1 "$second")"
[ "$one" = "$two" ] || { echo "The orders went to different riders." >&2; exit 1; }

for order in "$first" "$second"; do post "${rider_token[$one]}" "/api/orders/$order/status" '{"status":"PICKED_UP"}' > /dev/null; done
for order in "$first" "$second"; do post "${rider_token[$one]}" "/api/orders/$order/status" '{"status":"DELIVERED"}' > /dev/null; done
echo "Both collected together and delivered: $(show 0 "$first" | jq -r .status), $(show 1 "$second" | jq -r .status)"
