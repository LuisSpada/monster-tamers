# API Test Collections (Bruno)

Bruno collection providing both **isolated component tests** and **full Gateway
integration tests** for the Auth, Player, Monster, and Encounter services. Public endpoints have successful and negative-path tests; read-only endpoints without input use authentication or unknown-resource errors rather than input-validation cases.

## Layout

- `auth/`, `player/`, `monster/`, `encounter/` — Bruno `.bru` requests grouped
  by service
- `rules/` — invalid teams, credentials, and token tampering
- `isolation/` — cross-account ownership boundaries and locked-encounter access
- `gameplay/` — verifies battle rewards and persistent state before/after a
  battle and a new login
- `internal/` — selected internal API cases using a scoped service JWT
  (component run only)
- `environments/component.bru` — targets each internal service directly
  (`https://localhost:8081`–`8084`) for component tests
- `environments/gateway.bru` — targets the API Gateway (`https://localhost:8080`)
  for full-stack integration tests
- `export/` — Postman v2.1 JSON exports of the collection and both environments
  (`monster-tamers.postman_collection.json`,
  `component.postman_environment.json`, `gateway.postman_environment.json`),
  importable into Bruno or Postman

## Prerequisites

- Running Docker stack initialized via `tls-init` (see root
  [README.md](../../README.md#get-started)) so
  `infrastructure/runtime/tls/ca.crt` exists
- **Node.js 24** (`npx` invokes `@usebruno/cli@2.15.1`), **`jq`**, **`curl`**,
  and **`openssl`** *(required in `component` mode to sign `internalToken`; on
  Windows use Git Bash or WSL)*

## Running via CLI (`run.sh`)

Before invoking the Bruno CLI, `tests/bruno/run.sh` automatically:
1. Registers and confirms a fresh primary account (reading the 6-digit code from
   `auth-service` logs).
2. Waits for starter monsters and runs battles until a monster earns a pending
   stat point.
3. Starts a second pending registration (`pendingEmail`) so the confirmation
   endpoint can be tested with live credentials.
4. Registers, confirms, and waits for starter monsters for a second confirmed
   account (`otherEmail`) used by `isolation/` ownership tests.
5. In `component` mode, generates a temporary mTLS client-certificate config and
   signs a short-lived `SCOPE_internal` JWT (`internalToken`).
6. Passes `--cacert infrastructure/runtime/tls/ca.crt` to `@usebruno/cli@2.15.1`.

### 1. Full Gateway Integration Tests

With the standard stack running (`docker compose -f backend/compose.yaml up --build -d --wait`):

```bash
./tests/bruno/run.sh gateway
```

> **Note (Gateway rate limiting):** If you run the full suite several times
> back-to-back, you may hit the Gateway's `120 req/min` per-IP limit (`429`).
> Temporarily disable it with
> `GATEWAY_RATE_LIMIT_ENABLED=false docker compose -f backend/compose.yaml up -d gateway-service`
> and re-enable afterward with `docker compose -f backend/compose.yaml up -d gateway-service`.

### 2. Isolated Component Tests

Start the stack with the component-test overlay that publishes internal service
ports `8081–8084` to `localhost`:

```bash
docker compose -f backend/compose.yaml -f backend/compose.component-tests.yaml up --build -d --wait
./tests/bruno/run.sh component
```

> **Certificate note:** `run.sh` automatically trusts the local CA
> (`--cacert infrastructure/runtime/tls/ca.crt`). When finished with component
> tests, stop the port overlay so internal ports are no longer published to the
> host:
> ```bash
> docker compose -f backend/compose.yaml down
> docker compose -f backend/compose.yaml up -d --wait
> ```

### Expected Outcome

All valid (`2xx`) and invalid-input assertions pass. HTML reports are written to
`tests/bruno/results/gateway.html` and `tests/bruno/results/component.html`
(git-ignored).

## Running in the Bruno or Postman GUI

1. Open `tests/bruno/` directly in Bruno, or import the JSON files from
   `tests/bruno/export/` into Bruno or Postman.
2. Select either the `gateway` or `component` environment.
3. Configure custom CA verification using `infrastructure/runtime/tls/ca.crt`
   (or trust the local CA in your OS store via
   [infrastructure/tls/README.md](../../infrastructure/tls/README.md#trusting-the-local-ca-in-browsers-and-os-stores)).
4. Set the runtime variables `email`, `password`, `pendingEmail`, `otherEmail`,
   `registrationId`, and `confirmationCode` manually before running the
   collection (plus `internalToken` with `scope: internal` if running the
   `internal/` folder in `component` mode).

## Component mTLS and coverage limitations

`run.sh component` creates a temporary `results/client-cert.json` referencing the locally generated
`gateway-service/server.p12`, supplies its passphrase and invokes Bruno with `--client-cert-config`.
The runner removes this temporary file on exit. Never commit it, the P12, or TLS passwords.
It also signs a short-lived internal-scope token for selected `/internal/**` checks.
Component ports are enabled only by `backend/compose.component-tests.yaml`; normal deployment does not expose them.

Negative cases include validation errors, unknown resources, rejected ownership, and missing/invalid
authentication. For bodyless read-only endpoints, there is no malformed request body to test.
`POST /api/auth/logout` is intentionally idempotent without a cookie, so a missing cookie is not an error.
The tests verify behavior, but they are not a claim that every internal API endpoint is covered.
