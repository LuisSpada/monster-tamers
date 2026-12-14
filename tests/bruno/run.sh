#!/usr/bin/env bash
set -euo pipefail

ENV="${1:-component}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
CA="$ROOT/infrastructure/runtime/tls/ca.crt"
COMPOSE_FILE="$ROOT/backend/compose.yaml"
API="https://localhost:8080/api"
RUN_ID="$(date +%s)"
PASSWORD="Bruno-Test-2026!"
BRUNO_CLI="@usebruno/cli@2.15.1"
CURL=(curl --silent --show-error --fail --connect-timeout 5 --max-time 30 --cacert "$CA")

# Windows Schannel cannot check revocation for our local development CA.
if curl --version | grep -qi Schannel; then
  CURL+=(--ssl-revoke-best-effort)
fi

case "$ENV" in
  component | gateway) ;;
  *) echo "usage: $0 [component|gateway] [bru options]" >&2; exit 2 ;;
esac

fail() {
  echo "FAILED: $*" >&2
  exit 1
}

post() {
  "${CURL[@]}" -X POST \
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
  "${CURL[@]}" -H "Authorization: Bearer $1" "$API$2"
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
    "${CURL[@]}" -X POST -H "Authorization: Bearer $1" \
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

# # A second confirmed account with its starter monsters, for the cross-account checks.
other_email="bruno-other-$RUN_ID@example.com"
other_registration_id="$(register "$other_email")"
post "/auth/registrations/$other_registration_id/confirmation" "{\"code\":\"$(confirmation_code "$other_email")\"}" > /dev/null
other_token="$(post /auth/login "{\"email\":\"$other_email\",\"password\":\"$PASSWORD\"}" | json_field accessToken)"
wait_for_starter_monsters "$other_token"

cd "$ROOT/tests/bruno"
mkdir -p results

folders=(auth player monster encounter rules isolation gameplay)
extra=()

# # Component tests call the services directly, which requires mTLS, and also cover /internal/**.
if [[ "$ENV" == "component" ]]; then
  runtime="$ROOT/infrastructure/runtime"
  cert_config="results/client-cert.json"
  trap 'rm -f "$ROOT/tests/bruno/$cert_config"' EXIT
  # The pfx path is relative to the collection, so it also resolves for Node.js on Windows.
  jq -n --arg passphrase "$(cat "$runtime/tls/tls-password.txt")" '{
    enabled: true,
    certs: [{
      domain: "localhost",
      type: "pfx",
      pfxFilePath: "../../infrastructure/runtime/tls/gateway-service/server.p12",
      passphrase: $passphrase
    }]
  }' > "$cert_config"

  # Short-lived service token, signed like the ones the services mint for /internal/**.
  b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
  now="$(date +%s)"
  unsigned="$(printf '{"alg":"HS256","typ":"JWT"}' | b64url).$(printf '{"sub":"bruno-tests","scope":"internal","iat":%s,"exp":%s}' "$now" "$((now + 600))" | b64url)"
  signature="$(printf '%s' "$unsigned" | openssl dgst -sha256 -hmac "$(cat "$runtime/jwt-secret.txt")" -binary | b64url)"

  folders+=(internal)
  extra=(--client-cert-config "$cert_config" --env-var "internalToken=$unsigned.$signature")
fi

npx --yes "$BRUNO_CLI" run "${folders[@]}" \
  --env "$ENV" \
  ${extra[@]+"${extra[@]}"} \
  --env-var "pendingEmail=$pending_email" \
  --env-var "otherEmail=$other_email" \
  --cacert "$CA" \
  --env-var "email=$email" \
  --env-var "password=$PASSWORD" \
  --env-var "registrationId=$pending_registration_id" \
  --env-var "confirmationCode=$pending_code" \
  --reporter-html "results/$ENV.html" \
  --reporter-skip-all-headers \
  "${@:2}"
