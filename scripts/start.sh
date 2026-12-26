#!/usr/bin/env bash
# Starts the backend against the database in .env.local (written by "neon env pull").
#
#   scripts/start.sh                      build and start the backend
#   scripts/start.sh ./mvnw ...           run another command with the same settings
#
# Turns Neon's address into the form Java needs, and never prints a secret.
# Variables that are already set win over the file.
set -euo pipefail
cd "$(dirname "$0")/.."
file=${ENV_FILE:-.env.local}

stop() { echo "$1" >&2; exit 1; }
[ -f "$file" ] || stop "$file is missing. Run: neon env pull"
chmod 600 "$file"

# Reads one value. The file is not executed as a script.
value() {
  local line
  line=$(grep -m1 "^$1=" "$file" || true)
  line=${line#*=}
  line=${line%\"}
  printf '%s' "${line#\"}"
}

# Turns %40 back into @, and so on.
decode() { printf '%b' "${1//%/\\x}"; }

# The direct address: the migrations at startup need it, and the backend has its own pool.
address=$(value DATABASE_URL_UNPOOLED)
[[ $address =~ ^postgres(ql)?://([^:]+):([^@]+)@([^?]+) ]] || stop "$file has no usable DATABASE_URL_UNPOOLED."
DATABASE_USERNAME=$(decode "${BASH_REMATCH[2]}")
DATABASE_PASSWORD=$(decode "${BASH_REMATCH[3]}")
DATABASE_URL="jdbc:postgresql://${BASH_REMATCH[4]}?sslmode=require&channelBinding=require"
export DATABASE_URL DATABASE_USERNAME DATABASE_PASSWORD

# Created once and kept: with a new token secret everybody would have to log in again.
for name in TOKEN_SECRET HANDOVER_SECRET; do
  if [ -z "${!name:-}" ] && [ -z "$(value $name)" ]; then
    printf '\n%s=%s\n' "$name" "$(openssl rand -hex 32)" >> "$file"
    echo "Created $name in $file."
  fi
done
for name in TOKEN_SECRET HANDOVER_SECRET PAYMENT_WEBHOOK_SECRET EVAL_ENABLED ADMIN_EMAIL ADMIN_PASSWORD \
    SERVER_PORT DATABASE_POOL_SIZE DISPATCH_WORKERS DISPATCH_BATCHING SUPPORT_MODEL_URL SUPPORT_MODEL_NAME SUPPORT_MODEL_KEY \
    SUPPORT_MODEL_THINKING; do
  [ -n "${!name:-}" ] || printf -v "$name" '%s' "$(value $name)"
  if [ -n "${!name}" ]; then export "${name?}"; else unset "$name"; fi
done
[ -n "${PAYMENT_WEBHOOK_SECRET:-}" ] || stop "Set PAYMENT_WEBHOOK_SECRET, for example in $file."

# Any profile but dev, so that a missing secret stops the start.
export SPRING_PROFILES_ACTIVE=${SPRING_PROFILES_ACTIVE:-prod}

[ $# -eq 0 ] || exec "$@"
./mvnw -q -B -DskipTests package
exec java -jar target/tomato-live-backend-0.0.1-SNAPSHOT.jar
