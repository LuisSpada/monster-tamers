#!/usr/bin/env bash
set -euo pipefail

ENV="${1:-component}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
CA="$ROOT/infrastructure/runtime/tls/ca.crt"
COMPOSE_FILE="$ROOT/backend/compose.yaml"
API="https://localhost:8080/api"
RUN_ID="$(date +%s)"
PASSWORD="Bruno-Test-2026!"

fail() {
  echo "FAILED: $*" >&2
  exit 1
}

post() {
  curl --silent --show-error --fail --cacert "$CA" -X POST \
    -H 'Content-Type: application/json' -d "$2" "$API$1"
}

json_field() {
  sed -E "s/.*\"$1\":\"([^\"]+)\".*/\1/"
}

register() {
  post /auth/registrations "{\"email\":\"$1\",\"password\":\"$PASSWORD\",\"confirmPassword\":\"$PASSWORD\"}" \
    | json_field registrationId
}

confirmation_code() {
  for _ in $(seq 1 20); do
    local code
    code="$(docker compose -f "$COMPOSE_FILE" logs --no-log-prefix auth-service 2>/dev/null \
      | grep -A3 "email to $1" \
      | grep -oE 'confirmation code is: [0-9]{6}' \
      | grep -oE '[0-9]{6}' \
      | tail -1 || true)"
    if [[ -n "$code" ]]; then
      echo "$code"
      return
    fi
    sleep 1
  done
  fail "no confirmation code for $1 in the auth-service logs"
}

get() {
  curl --silent --show-error --fail --cacert "$CA" -H "Authorization: Bearer $1" "$API$2"
}

wait_for_starter_monsters() {
  for _ in $(seq 1 30); do
    if get "$1" /monsters | jq -e 'length > 0' > /dev/null; then
      return
    fi
    sleep 1
  done
  fail "no starter monsters"
}

battle_until_stat_point() {
  local encounter_id
  local team
  encounter_id="$(get "$1" /encounters | jq -r '.[0].id')"
  team="$(get "$1" /monsters | jq -c '{monsterIds: [.[:3][].id]}')"
  for _ in $(seq 1 20); do
    if get "$1" /monsters | jq -e 'any(.pendingPoints > 0)' > /dev/null; then
      return
    fi
    curl --silent --show-error --fail --cacert "$CA" -X POST -H "Authorization: Bearer $1" \
      -H 'Content-Type: application/json' -d "$team" "$API/encounters/$encounter_id/battles" > /dev/null
  done
  fail "no monster earned a stat point"
}

email="bruno-$RUN_ID@example.com"
registration_id="$(register "$email")"
post "/auth/registrations/$registration_id/confirmation" "{\"code\":\"$(confirmation_code "$email")\"}" > /dev/null
token="$(post /auth/login "{\"email\":\"$email\",\"password\":\"$PASSWORD\"}" | json_field accessToken)"
wait_for_starter_monsters "$token"
battle_until_stat_point "$token"

pending_email="bruno-pending-$RUN_ID@example.com"
pending_registration_id="$(register "$pending_email")"
pending_code="$(confirmation_code "$pending_email")"

cd "$ROOT/tests/bruno"
mkdir -p results
npx --yes @usebruno/cli@2 run \
  --env "$ENV" \
  --cacert "$CA" \
  --env-var "email=$email" \
  --env-var "password=$PASSWORD" \
  --env-var "registrationId=$pending_registration_id" \
  --env-var "confirmationCode=$pending_code" \
  --reporter-html "results/$ENV.html" \
  "${@:2}"
