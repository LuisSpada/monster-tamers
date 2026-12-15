# Infrastructure, Verification & CI

This guide covers the Docker Compose topology, runtime security verification
(HTTPS, mTLS, PostgreSQL TLS, non-root containers, end-to-end smoke test), local
security scans, and GitHub Actions CI workflows.

- For clean-clone setup and start/stop commands, see the root [README.md](../README.md).
- For TLS certificate generation (`tls-init`) and OS/browser CA trust, see
  [infrastructure/tls/README.md](tls/README.md).
- For service ports, Gateway routes, and `.env`/SMTP configuration, see
  [backend/README.md](../backend/README.md).

---

## Docker Compose Topology

Root `compose.yaml` (`name: backend`, `include: [backend/compose.yaml]`) defines
the complete backend stack on one private bridge network (`backend`) —
completely independent of the frontend:

- **One-shot bootstrap container (1):**
  - `tls-init` (pinned `alpine:3.25.0` with `openssl` +
    `openjdk21-jre-headless`; image defaults to `USER init`, UID 1000) —
    Compose maps `LOCAL_UID`/`LOCAL_GID` (default `1000:1000`) for bind-mount
    ownership; initialization rejects UID 0. It runs automatically before all
    services (`depends_on: service_completed_successfully`), idempotently
    generates local TLS certificates and runtime secrets, and stages
    per-service least-privilege read-only mount directories under
    `infrastructure/runtime/mounts/<service>/{tls,secrets}`
- **Publicly exposed container (1):**
  - `gateway-service` (`8080:8080`, `USER app`, pinned `alpine:3.25.0`) — Spring
    Cloud Gateway (one-way HTTPS at the edge, mTLS client downstream, CORS for
    standalone frontends)
- **Private internal microservices (5):** `auth-service`, `player-service`,
  `monster-service`, `encounter-service`, `simulator-service` (all `USER app` on
  pinned `alpine:3.25.0`, enforcing `SERVER_SSL_CLIENT_AUTH=need` and
  `SCOPE_internal` JWTs on `/internal/**`)
- **Private PostgreSQL 17.11 databases (4):** `postgres` (`auth-postgres-data`),
  `player-postgres` (`player-postgres-data`), `monster-postgres`
  (`monster-postgres-data`), `encounter-postgres` (`encounter-postgres-data`),
  sharing the hardened `backend-postgres:17.11-alpine` image
  (`infrastructure/postgres/Dockerfile`: `su-exec` replacing `gosu`, squashed
  from pinned `postgres:17.11-alpine`, running as non-root `USER postgres` with
  `ssl=on`)
- **Standalone frontend (outside `compose.yaml` / `backend/compose.yaml`):**
  - `frontend/compose.yaml` (`3000:8080`) — unprivileged Nginx (`USER nginx` on
    pinned `alpine:3.25.0`) serving static SPA assets over HTTPS/TLS on its own
    isolated network; the browser calls `https://localhost:8080/api` directly
    over HTTPS
- **Optional profile:**
  - `performance` (`locust`, pinned `locustio/locust:2.37.10@sha256:...`) — runs
    Locust load tests inside the `backend` network (see
    [tests/performance/README.md](../tests/performance/README.md))
- **Component-test override:** `backend/compose.component-tests.yaml` publishes
  internal ports `8081–8084` for isolated Bruno component runs (see
  [tests/bruno/README.md](../tests/bruno/README.md)).
- **Least-privilege secret mounts:** Each service mounts **only** its authorized
  read-only subset under `/run/tls:ro` and `/run/secrets:ro` (`ca.key` is never
  mounted into any container; `gateway-service` only receives `tls_password`).

Validate the Compose configuration without printing secrets (works on a clean
clone before `tls-init` has run):

```bash
docker compose config --quiet
docker compose -f backend/compose.yaml config --quiet
docker compose config --services
```

*(Never share the full output of `docker compose config` when using `--env-file`
as it prints interpolated credentials.)*

---

## Runtime and Security Verification

Run these commands from the repository root while the stack is running
(`docker compose -f backend/compose.yaml up --build -d --wait`).

### 1. Gateway & Frontend HTTPS, OpenAPI Routing & Security Headers

```bash
# Gateway health
curl -fsSL --cacert infrastructure/runtime/tls/ca.crt \
  https://localhost:8080/actuator/health

# Routed OpenAPI docs through Gateway
for svc in auth players monsters encounters; do
  curl -fsSL --cacert infrastructure/runtime/tls/ca.crt \
    "https://localhost:8080/docs/${svc}/v3/api-docs" > /dev/null \
    && echo "OK: /docs/${svc}/v3/api-docs"
done

# Frontend HTTPS + security headers (CSP, nosniff, DENY, Referrer-Policy)
curl -fsSL --cacert infrastructure/runtime/tls/ca.crt -I https://localhost:3000/
```

On Windows, if `curl -V` reports **Schannel** and curl cannot determine the
certificate revocation status, add `--ssl-revoke-best-effort` to the curl
command. This only permits unavailable revocation status; `--cacert` and normal
certificate-chain and hostname verification remain enabled.

### 2. Plaintext HTTP & Untrusted Certificate Rejection

All three commands below should **fail** (confirming plaintext HTTP is disabled and
clients must trust the CA):

```bash
curl --fail --silent --max-time 5 http://localhost:8080/actuator/health || echo "Gateway HTTP rejected (expected)"
curl --fail --silent --max-time 5 http://localhost:3000/ || echo "Frontend HTTP rejected (expected)"
curl --fail --silent --max-time 5 https://localhost:8080/actuator/health || echo "Untrusted Gateway TLS rejected (expected)"
```

*(Note: the third command only fails if `ca.crt` is **not** installed in your
system trust store.)*

### 3. Verify Internal mTLS

Internal services enforce Mutual TLS (`server.ssl.client-auth=need`). Calling an
internal service without a client certificate must fail, while presenting the
container's `server.p12` keystore must return `{"status":"UP"}`:

```bash
docker compose -f backend/compose.yaml exec -T auth-service sh -c '
  set -euo pipefail
  tls_pass="$(cat /run/secrets/tls_password)"

  for target in \
    https://auth-service:8081/actuator/health \
    https://player-service:8082/actuator/health \
    https://monster-service:8083/actuator/health \
    https://encounter-service:8084/actuator/health \
    https://simulator-service:8085/actuator/health
  do
    if curl --fail --silent --max-time 5 --cacert /run/tls/ca.crt "$target" >/dev/null 2>&1; then
      echo "FAIL: $target accepted request without client cert" && exit 1
    fi
    curl --fail --show-error --silent --max-time 5 \
      --cacert /run/tls/ca.crt \
      --cert-type P12 \
      --cert "/run/tls/server.p12:$tls_pass" \
      "$target" >/dev/null
    echo "mTLS OK: $target"
  done
'
```

### 4. Verify PostgreSQL TLS

Confirm `ssl = on` and active SSL connections on all four databases:

```bash
for pair in \
  "postgres:monster_tamers_auth" \
  "player-postgres:monster_tamers_player" \
  "monster-postgres:monster_tamers_monster" \
  "encounter-postgres:monster_tamers_encounter"
do
  svc="${pair%%:*}"; db="${pair#*:}"
  echo -n "$svc ssl="
  docker compose -f backend/compose.yaml exec -T "$svc" psql -U "$db" -d "$db" -tAc "SHOW ssl;"
  echo -n "$svc active_ssl_connections="
  docker compose -f backend/compose.yaml exec -T "$svc" psql -U "$db" -d "$db" -tAc "SELECT count(*) FROM pg_stat_ssl WHERE ssl = true;"
done
```

Expected: `ssl=on` and `active_ssl_connections >= 1` for every database.

### 5. Verify Non-Root Container Users & Least-Privilege Mounts

```bash
for svc in gateway-service auth-service player-service monster-service encounter-service simulator-service; do
  echo -n "$svc -> "
  docker compose exec -T "$svc" id
done

for db in postgres player-postgres monster-postgres encounter-postgres; do
  echo -n "$db -> "
  docker compose exec -T "$db" id
  echo -n "$db PID 1 -> "
  docker compose exec -T "$db" ps -o pid,user,comm | awk '$1 == 1 {print $1, $2, $3}'
done

# If standalone Docker frontend is running:
echo -n "frontend -> "
docker compose -f frontend/compose.yaml exec -T frontend id
```

Expected: `uid` is non-zero across **all** containers (`app` on all 6 backend
services, `postgres` UID `70` and PID 1 on all 4 databases, `nginx` on
standalone `frontend`, and `tls-init` using UID `1000` by default or the
non-zero `LOCAL_UID` override).

### 6. End-to-End Gameplay Smoke Test

Requires `bash`, `curl`, and `jq` (on Windows use Git Bash or WSL):

```bash
./infrastructure/tests/gameplay-smoke.sh
```

Expected outcome: registers two accounts, confirms both via `auth-service` logs,
verifies cross-account monster rejection, saves a valid team, executes a battle
through the HTTPS Gateway, and confirms persisted battle history and player
progress.

---

## Local Security Scans

In addition to backend SpotBugs + FindSecBugs (`cd backend && ./mvnw test-compile spotbugs:check`)
and frontend `npm audit --audit-level=high`, you can run the same Trivy scans
used in CI locally (requires [Trivy](https://trivy.dev/) installed), plus Docker
Scout:

```bash
# Filesystem vulnerability & secret scans
trivy fs --scanners vuln,secret --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 backend
trivy fs --scanners vuln,secret --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 frontend

# Container image scans across all 9 unique built images (6 backend + postgres + tls-init + standalone frontend)
for image in $( { docker compose config --images | grep '^backend-'; docker compose -f frontend/compose.yaml config --images | grep '^frontend-'; } | sort -u ); do
  echo "=== Trivy: $image ==="
  trivy image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 "$image"
  echo "=== Docker Scout: $image ==="
  docker scout quickview "$image"
done
```

Expected outcome: exit code `0` with **0 fixable CRITICAL/HIGH** vulnerabilities
(and `0C 0H 0M 0L` + `Default non-root user` across all 9 built images in
Docker Scout; see recorded Trivy logs in
[docs/security/trivy/trivy-results_final.txt](../docs/security/trivy/trivy-results_final.txt)).

---

## GitHub Actions CI Workflows

All three workflows live under `.github/workflows/` and can also be triggered
manually via `workflow_dispatch`:

| Workflow | Triggers | Jobs & Checks | Expected Outcome |
|---|---|---|---|
| [backend-ci.yml](../.github/workflows/backend-ci.yml) | PR & push (`main`, `release/v1`) touching `backend/**`, `.github/workflows/backend-ci.yml` | `prepare` (single shared Maven repository & wrapper cache using [ci-settings.xml](../backend/.mvn/ci-settings.xml)), `shared-verify` (`shared-contracts`, `shared-web`, `shared-outbox`), `service-verify` (per-service matrix across all 6 services), `security-scan` (SpotBugs + FindSecBugs `spotbugs:check` + Trivy `fs` `vuln,secret` `CRITICAL,HIGH`) | All Maven/Testcontainers suites pass; 0 SpotBugs/FindSecBugs errors; 0 fixable CRITICAL/HIGH vulns or secrets |
| [frontend-ci.yml](../.github/workflows/frontend-ci.yml) | PR & push (`main`, `release/v1`) touching `frontend/**`, `.github/workflows/frontend-ci.yml` | `verify` (`npm ci`, `npm run lint`, `npm test`, `npm run build`), `security-scan` (`npm audit --audit-level=high` + Trivy `fs` `vuln,secret` `CRITICAL,HIGH`) | Lint, Vitest, and production build pass; 0 high/critical npm or Trivy findings |
| [infrastructure-ci.yml](../.github/workflows/infrastructure-ci.yml) | PR & push (`main`, `release/v1`) touching `compose.yaml`, `backend/**`, `frontend/**`, `infrastructure/**`, `tests/bruno/**`, `.github/ci/compose.m2-cache.yaml`, `.github/workflows/infrastructure-ci.yml` | Validates clean-clone Compose configs & frontend decoupling, builds all 9 images, bootstraps runtime TLS/secrets via `tls-init`, validates PKCS12 stores & git-ignore rules, Trivy-scans all 9 unique images (`CRITICAL,HIGH --ignore-unfixed`), checks non-root users across all 11 containers (6 backend + 4 Postgres PID 1 + frontend) and least-privilege secret isolation, boots backend via root `compose.yaml` + `backend/compose.component-tests.yaml` (`GATEWAY_RATE_LIMIT_CAPACITY=2000`), runs `gameplay-smoke.sh` and Bruno suites, starts standalone `frontend/compose.yaml`, verifies network isolation, HTTPS/CSP/CORS headers, plaintext/untrusted rejection, internal mTLS, PostgreSQL TLS, container health, and tears down both stacks | All security, decoupling, clean-clone bootstrap, TLS/mTLS/DB-TLS, smoke, Bruno, and health checks pass cleanly |

---

## Git Secret-Hygiene Checks

Confirm generated runtime secrets are ignored and never tracked or staged:

```bash
git check-ignore -v \
  infrastructure/runtime/tls/ca.key \
  infrastructure/runtime/tls/truststore.p12 \
  infrastructure/runtime/tls/tls-password.txt \
  infrastructure/runtime/jwt-secret.txt \
  infrastructure/runtime/email-encryption-key.txt \
  infrastructure/runtime/db-passwords/auth.txt \
  infrastructure/runtime/mounts/auth-service/secrets/jwt_secret

# Both commands below must produce no output:
git ls-files | grep -E 'runtime/tls|runtime/db-passwords|runtime/mounts|jwt-secret|email-encryption-key|\.p12$|\.key$|tls-password' || true
git diff --cached --name-only | grep -E 'runtime/tls|runtime/db-passwords|runtime/mounts|jwt-secret|email-encryption-key|\.p12$|\.key$|tls-password' || true
```

---

## Production Deployment Notes

The locally generated CA, certificates, and secret files under
`infrastructure/runtime/` are strictly for local development and evaluation.
Before deploying outside a local machine:

- Inject TLS certificates, `jwt_secret`, `email_encryption_key`, and database
  credentials through a platform secret manager (e.g., Kubernetes Secrets +
  cert-manager, HashiCorp Vault, AWS Secrets Manager/ACM, or Azure Key Vault).
- Set `MAIL_MODE=smtp` with a real SMTP provider instead of `logging`.
- Keep TLS certificate-chain and hostname verification enabled everywhere.

### Bruno verification in Infrastructure CI

The infrastructure workflow runs `bash tests/bruno/run.sh component` with mTLS client certificates,
then `bash tests/bruno/run.sh gateway` against the complete HTTPS stack. Both runs use real
registration and JWTs, and check gameplay, ownership and persistence. The workflow uploads
`tests/bruno/results/*.html` using `actions/upload-artifact` with `if: always()` for diagnostics.
The `tests/bruno/**` path also triggers this workflow.
