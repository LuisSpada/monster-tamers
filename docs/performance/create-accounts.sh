#!/usr/bin/env bash
set -euo pipefail

COUNT="${1:-50}"
API="${API:-https://localhost:8080/api}"
CA="${CA:-infrastructure/runtime/tls/ca.crt}"
COMPOSE_FILE="${COMPOSE_FILE:-backend/compose.yaml}"
OUTPUT="${OUTPUT:-tests/performance/accounts.csv}"
PASSWORD="Load-Test-2026!"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

fail() {
  echo "FAILED: $*" >&2
  exit 1
}

post() {
  local path="$1"
  local body="$2"

  curl --silent --show-error --cacert "$CA" -X POST -o "$WORK_DIR/body" -w '%{http_code}' \
    -H 'Content-Type: application/json' -d "$body" "$API$path"
}

confirmation_code() {
  local email="$1"

  for _ in $(seq 1 20); do
    local code
    code="$(docker compose -f "$COMPOSE_FILE" logs --no-log-prefix auth-service 2>/dev/null \
      | grep -A3 "email to $email" \
      | grep -oE 'confirmation code is: [0-9]{6}' \
      | grep -oE '[0-9]{6}' \
      | tail -1 || true)"
    if [[ -n "$code" ]]; then
      echo "$code"
      return
    fi
    sleep 1
  done

  fail "no confirmation code for $email in the auth-service logs"
}

run_id="$(date +%s)"
echo "email,password" > "$OUTPUT"

for i in $(seq 1 "$COUNT"); do
  email="load-$run_id-$i@example.com"

  status="$(post /auth/registrations \
    "{\"email\":\"$email\",\"password\":\"$PASSWORD\",\"confirmPassword\":\"$PASSWORD\"}")"
  [[ "$status" == "202" ]] || fail "register $email: HTTP $status: $(cat "$WORK_DIR/body")"
  registration_id="$(jq -r .registrationId "$WORK_DIR/body")"

  status="$(post "/auth/registrations/$registration_id/confirmation" "{\"code\":\"$(confirmation_code "$email")\"}")"
  [[ "$status" == "201" ]] || fail "confirm $email: HTTP $status: $(cat "$WORK_DIR/body")"

  echo "$email,$PASSWORD" >> "$OUTPUT"
  echo "Created $i/$COUNT: $email"
done

echo "Accounts written to $OUTPUT"
