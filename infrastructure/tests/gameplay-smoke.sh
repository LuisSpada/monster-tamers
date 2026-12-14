#!/usr/bin/env bash
set -euo pipefail

API="${API:-https://localhost:8080/api}"
CA="${CA:-infrastructure/runtime/tls/ca.crt}"
COMPOSE_FILE="${COMPOSE_FILE:-backend/compose.yaml}"
PASSWORD="Smoke-Test-2026!"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

fail() {
  echo "FAILED: $*" >&2
  exit 1
}

call() {
  local method="$1"
  local path="$2"
  local token="${3:-}"
  local body="${4:-}"

  local args=(--silent --show-error --cacert "$CA" -X "$method" -o "$WORK_DIR/body" -w '%{http_code}')

  if curl -V | grep -qi 'Schannel'; then
      args+=(--ssl-revoke-best-effort)
  fi
  args+=(-b "$WORK_DIR/cookies" -c "$WORK_DIR/cookies")
  if [[ -n "$token" ]]; then
    args+=(-H "Authorization: Bearer $token")
  fi
  if [[ -n "$body" ]]; then
    args+=(-H 'Content-Type: application/json' -d "$body")
  fi

  curl "${args[@]}" "$API$path"
}

expect_status() {
  local expected="$1"
  local actual="$2"
  local step="$3"

  if [[ "$actual" != "$expected" ]]; then
    fail "$step: expected HTTP $expected, got $actual: $(cat "$WORK_DIR/body")"
  fi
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

register_and_login() {
  local email="$1"
  local status

  status="$(call POST /auth/registrations "" \
    "{\"email\":\"$email\",\"password\":\"$PASSWORD\",\"confirmPassword\":\"$PASSWORD\"}")"
  expect_status 202 "$status" "register $email"
  local registration_id
  registration_id="$(jq -r .registrationId "$WORK_DIR/body")"

  local code
  code="$(confirmation_code "$email")"

  status="$(call POST "/auth/registrations/$registration_id/confirmation" "" "{\"code\":\"$code\"}")"
  expect_status 201 "$status" "confirm $email"

  status="$(call POST /auth/login "" "{\"email\":\"$email\",\"password\":\"$PASSWORD\"}")"
  expect_status 200 "$status" "log in $email"
  jq -r .accessToken "$WORK_DIR/body"
}

starter_monster_ids() {
  local token="$1"
  local status

  for _ in $(seq 1 30); do
    status="$(call GET /monsters "$token")"
    expect_status 200 "$status" "list monsters"
    if [[ "$(jq length "$WORK_DIR/body")" -gt 0 ]]; then
      jq -c '[.[].id]' "$WORK_DIR/body"
      return
    fi
    sleep 2
  done

  fail "starter monsters did not arrive within 60 seconds"
}

run_id="$(date +%s)-$RANDOM"

echo "Registering two players"
token_a="$(register_and_login "smoke-a-$run_id@example.com")"
token_b="$(register_and_login "smoke-b-$run_id@example.com")"

echo "Waiting for starter monsters"
monsters_a="$(starter_monster_ids "$token_a")"
monsters_b="$(starter_monster_ids "$token_b")"

echo "Saving a team in reversed collection order"
team="$(jq -c 'reverse' <<< "$monsters_a")"
status="$(call PUT /monsters/team "$token_a" "{\"monsterIds\":$team}")"
expect_status 200 "$status" "save team"

status="$(call GET /monsters/team "$token_a")"
expect_status 200 "$status" "read team"
saved_team="$(jq -c .monsterIds "$WORK_DIR/body")"
if [[ "$saved_team" != "$team" ]]; then
  fail "saved team order $saved_team differs from submitted $team"
fi

echo "Rejecting another player's monster"
foreign_team="$(jq -c --argjson foreign "$monsters_b" '[.[0], $foreign[0]]' <<< "$monsters_a")"
status="$(call PUT /monsters/team "$token_a" "{\"monsterIds\":$foreign_team}")"
expect_status 422 "$status" "save team with another player's monster"

echo "Playing the first encounter"
status="$(call GET /encounters "$token_a")"
expect_status 200 "$status" "list encounters"
encounter_id="$(jq -r 'map(select(.status == "available")) | .[0].id' "$WORK_DIR/body")"
if [[ "$encounter_id" == "null" ]]; then
  fail "no available encounter"
fi

status="$(call POST "/encounters/$encounter_id/battles" "$token_a" "{\"monsterIds\":$team}")"
expect_status 200 "$status" "start battle"
outcome="$(jq -r .outcome "$WORK_DIR/body")"
battle_id="$(jq -r .id "$WORK_DIR/body")"
participants="$(jq -c '[.participants[].monsterId]' "$WORK_DIR/body")"
if [[ "$outcome" != "victory" && "$outcome" != "defeat" ]]; then
  fail "unexpected battle outcome $outcome"
fi
if [[ "$participants" != "$team" ]]; then
  fail "battle participants $participants differ from the team $team"
fi

status="$(call GET /encounters/battles "$token_a")"
expect_status 200 "$status" "list battle history"
if [[ "$(jq --arg id "$battle_id" 'map(select(.id == $id)) | length' "$WORK_DIR/body")" != "1" ]]; then
  fail "battle $battle_id is missing from the history"
fi

echo "Keeping progress after logging out and back in"
email_a="smoke-a-$run_id@example.com"
status="$(call POST /auth/login "" "{\"email\":\"$email_a\",\"password\":\"$PASSWORD\"}")"
expect_status 200 "$status" "log in before logout"

status="$(call POST /auth/logout)"
expect_status 204 "$status" "log out"

status="$(call POST /auth/login "" "{\"email\":\"$email_a\",\"password\":\"$PASSWORD\"}")"
expect_status 200 "$status" "log in again"
token_a="$(jq -r .accessToken "$WORK_DIR/body")"

status="$(call GET /encounters/battles "$token_a")"
expect_status 200 "$status" "list battle history after logging in again"
if [[ "$(jq --arg id "$battle_id" 'map(select(.id == $id)) | length' "$WORK_DIR/body")" != "1" ]]; then
  fail "battle $battle_id is missing from the history after logging in again"
fi

status="$(call GET /monsters/team "$token_a")"
expect_status 200 "$status" "read team after logging in again"
if [[ "$(jq -c .monsterIds "$WORK_DIR/body")" != "$team" ]]; then
  fail "team changed after logging in again"
fi

echo "Gameplay through the Gateway works: battle $battle_id ended in $outcome"
