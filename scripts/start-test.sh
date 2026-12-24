#!/usr/bin/env bash
# Checks scripts/start.sh with made-up values. Connects to nothing.
script=$(cd "$(dirname "$0")" && pwd)/start.sh
dir=$(mktemp -d)
file=$dir/env
passed=0
failed=0

check() {
  if [ "$2" = "$3" ]; then passed=$((passed + 1)); else failed=$((failed + 1)); echo "FAIL $1"; fi
}
run() { env -i PATH="$PATH" HOME="$HOME" ENV_FILE="$file" "$@" 2>&1; }
get() { run "${@:2}" bash "$script" printenv "$1" | tail -1; }

cat > "$file" <<'END'
DATABASE_URL=postgresql://u:x@pool-pooler.example/db
DATABASE_URL_UNPOOLED="postgresql://owner:p%40ss%2Fw@ep-1.example.tech/shop?sslmode=require&channel_binding=require"
PAYMENT_WEBHOOK_SECRET=hook
END

first=$(run bash "$script" true)
token=$(get TOKEN_SECRET)
check 'no secret is printed' '' "$(echo "$first" | grep -E "p@ss|p%40|$token")"
check 'direct address for Java' 'jdbc:postgresql://ep-1.example.tech/shop?sslmode=require&channelBinding=require' "$(get DATABASE_URL)"
check 'user' owner "$(get DATABASE_USERNAME)"
check 'password is decoded' 'p@ss/w' "$(get DATABASE_PASSWORD)"
check 'not the dev profile' prod "$(get SPRING_PROFILES_ACTIVE)"
check 'value from the file' hook "$(get PAYMENT_WEBHOOK_SECRET)"
check 'a set variable wins' 9999 "$(get SERVER_PORT SERVER_PORT=9999)"
check 'token secret is long' 64 "${#token}"
check 'token secret is kept' "$token" "$(get TOKEN_SECRET)"
check 'secrets differ' no "$([ "$token" = "$(get HANDOVER_SECRET)" ] && echo yes || echo no)"
check 'file is private' 600 "$(stat -c %a "$file")"
sed -i /PAYMENT/d "$file"
run bash "$script" true > /dev/null
check 'stops without the webhook secret' 1 $?
rm "$file"
run bash "$script" true > /dev/null
check 'stops without the file' 1 $?

rm -r "$dir"
echo "passed $passed, failed $failed"
[ $failed -eq 0 ]
