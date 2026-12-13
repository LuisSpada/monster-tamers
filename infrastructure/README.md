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

`backend/compose.yaml` defines the complete backend stack on one private bridge
network (`backend`) — completely independent of the frontend:

- **Publicly exposed container (1):**
  - `gateway-service` (`8080:8080`) — Spring Cloud Gateway (one-way HTTPS at the
    edge, mTLS client downstream, CORS for standalone frontends)
- **Private internal microservices (5):** `auth-service`, `player-service`,
  `monster-service`, `encounter-service`, `simulator-service` (all enforcing
  `SERVER_SSL_CLIENT_AUTH=need` and `SCOPE_internal` JWTs on `/internal/**`)
- **Private PostgreSQL 17 databases (4):** `postgres` (`auth-postgres-data`),
  `player-postgres` (`player-postgres-data`), `monster-postgres`
  (`monster-postgres-data`), `encounter-postgres` (`encounter-postgres-data`),
  all started with `ssl=on`
- **Standalone frontend (outside `backend/compose.yaml`):**
  - `frontend/compose.yaml` (`3000:8080`) — unprivileged Nginx (`USER 101`)
    serving static SPA assets over HTTPS/TLS on its own isolated network;
    the browser calls `https://localhost:8080/api` directly over HTTPS
- **Optional profiles:**
  - `setup` (`tls-init`) — generates local TLS material and runtime secrets
  - `performance` (`locust`) — runs Locust load tests inside the `backend`
    network (see [performance/README.md](../performance/README.md))
- **Component-test override:** `backend/compose.component-tests.yaml` publishes
  internal ports `8081–8084` for isolated Bruno component runs (see
  [tests/bruno/README.md](../tests/bruno/README.md)).
- **Docker secrets:** Seven read-only files under `infrastructure/runtime/`
  (`tls_password`, `jwt_secret`, `email_encryption_key`, and four `*_db_password`
  files) are mounted under `/run/secrets/`.

Validate the Compose configuration without printing secrets:

```bash
docker compose -f backend/compose.yaml config --quiet
docker compose -f backend/compose.yaml config --services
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

### 2. Plaintext HTTP & Untrusted Certificate Rejection

Both commands below should **fail** (confirming plaintext HTTP is disabled and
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

### 5. Verify Non-Root Container Users

```bash
for svc in gateway-service auth-service player-service monster-service encounter-service simulator-service; do
  echo -n "$svc -> "
  docker compose -f backend/compose.yaml exec -T "$svc" id
done

# If standalone Docker frontend is running:
echo -n "frontend -> "
docker compose -f frontend/compose.yaml exec -T frontend id
```

Expected: `uid` is non-zero (`app` on backend services, `101` on standalone `frontend`).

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
used in CI locally (requires [Trivy](https://trivy.dev/) installed):

```bash
# Filesystem vulnerability & secret scans
trivy fs --scanners vuln,secret --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 backend
trivy fs --scanners vuln,secret --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 frontend

# Container image scans across all 7 built application images (6 backend + standalone frontend)
for image in \
  $(docker compose -f backend/compose.yaml config --images | grep '^backend-') \
  $(docker compose -f frontend/compose.yaml config --images | grep '^frontend-'); do
  echo "=== Scanning $image ==="
  trivy image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 "$image"
done
```

Expected outcome: exit code `0` with **0 fixable CRITICAL/HIGH** vulnerabilities
(see recorded results in
[docs/requirements/security/trivy/trivy-results_final.txt](../docs/requirements/security/trivy/trivy-results_final.txt)).

---

## GitHub Actions CI Workflows

All three workflows live under `.github/workflows/` and can also be triggered
manually via `workflow_dispatch`:

| Workflow | Triggers | Jobs & Checks | Expected Outcome |
|---|---|---|---|
| [backend-ci.yml](../.github/workflows/backend-ci.yml) | PR & push (`main`, `release/v1`) touching `backend/**` | `verify` (`./mvnw clean verify`), `service-verify` (per-service matrix across all 6 services), `security-scan` (SpotBugs + FindSecBugs `spotbugs:check` + Trivy `fs` `vuln,secret` `CRITICAL,HIGH`) | All Maven/Testcontainers suites pass; 0 SpotBugs/FindSecBugs errors; 0 fixable CRITICAL/HIGH vulns or secrets |
| [frontend-ci.yml](../.github/workflows/frontend-ci.yml) | PR & push (`main`, `release/v1`) touching `frontend/**` | `verify` (`npm ci`, `npm run lint`, `npm test`, `npm run build`), `security-scan` (`npm audit --audit-level=high` + Trivy `fs` `vuln,secret` `CRITICAL,HIGH`) | Lint, Vitest, and production build pass; 0 high/critical npm or Trivy findings |
| [infrastructure-ci.yml](../.github/workflows/infrastructure-ci.yml) | PR & push (`main`, `release/v1`) touching `backend/**`, `frontend/**`, `infrastructure/**` | Generates ephemeral TLS/secrets, verifies git-ignore rules and Compose decoupling, builds & Trivy-scans all 7 images (`CRITICAL,HIGH --ignore-unfixed`), checks non-root users, boots backend independently, runs `gameplay-smoke.sh` and Bruno suites, starts standalone `frontend/compose.yaml`, verifies network isolation, HTTPS/CSP/CORS headers, plaintext/untrusted rejection, internal mTLS, PostgreSQL TLS, container health, and tears down both stacks | All security, decoupling, TLS/mTLS/DB-TLS, smoke, Bruno, and health checks pass cleanly |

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
  infrastructure/runtime/db-passwords/auth.txt

# Both commands below must produce no output:
git ls-files | grep -E 'runtime/tls|runtime/db-passwords|jwt-secret|email-encryption-key|\.p12$|\.key$|tls-password' || true
git diff --cached --name-only | grep -E 'runtime/tls|runtime/db-passwords|jwt-secret|email-encryption-key|\.p12$|\.key$|tls-password' || true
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
