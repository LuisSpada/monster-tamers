# Monster Tamers

Monster Tamers is a microservices web application for collecting monsters,
building teams, exploring encounters, and battling through a deterministic
server-side rules engine.

## Group: OMB

| Name | Email |
|---|---|
| Olzhas Jalmukhambetov | `o.jalmukhambetov@studenti.unipi.it` |
| Martin Thomas Waxenberger | `m.waxenberger@studenti.unipi.it` |
| Benjamin Luis Spada | `b.spada@studenti.unipi.it` |

## Documentation Map

This root README covers high-level architecture, **Get Started** (install,
build, run the backend, launch the frontend separately, and run the main tests),
and recovery/reset steps. Component-specific documentation lives in the
dedicated guides below:

| Area | Document | What it covers |
|---|---|---|
| **Backend** | [backend/README.md](backend/README.md) | Modules, service ports, Gateway routes, Maven & SpotBugs commands, Flyway migrations, `.env` & SMTP mail config, database inventory |
| **Frontend** | [frontend/README.md](frontend/README.md) | React/Vite stack, `http` vs. `mock` mode, `.env.local` dev server, Vitest/lint/build/`npm audit`, Nginx HTTPS container |
| **Infrastructure & CI** | [infrastructure/README.md](infrastructure/README.md) | Compose topology, HTTPS/mTLS/PostgreSQL-TLS/non-root checks, `gameplay-smoke.sh`, local Trivy scans, GitHub Actions CI workflows |
| **Local TLS & CA Trust** | [infrastructure/tls/README.md](infrastructure/tls/README.md) | `tls-init` & manual cert script, generated secret files, Windows/macOS/Linux/Firefox CA trust & regeneration |
| **API Tests (Bruno)** | [tests/bruno/README.md](tests/bruno/README.md) | Isolated component & full Gateway integration runs, collections, environments, certificates, Postman v2.1 exports |
| **Performance (Locust)** | [tests/performance/README.md](tests/performance/README.md) | Load-test scenario, rate-limit toggle, account seeding, Locust execution ([results](docs/performance-report.md)) |
| **API Walkthrough** | [docs/api-example.md](docs/api-example.md) | End-to-end `curl` example from registration to battle and history |
| **OpenAPI Specs** | [docs/openapi/](docs/openapi/) | Committed OpenAPI snapshots (`gateway`, `auth`, `player`, `monster`, `encounter`, `simulator`) |
| **Project Backlog** | [docs/development-verification/](docs/development-verification/) | Official backlog (`Monster_Tamers_Backlog.xlsx`), acceptance criteria (`Acceptance-Criteria.pdf`), and story dependencies (`Story-Dependencies.pdf`) |
| **Project Report** | [docs/OMB-report.pdf](docs/OMB-report.pdf) | Final Group OMB project report |
| **Threat Model** | [docs/security/THREAT_MODEL.md](docs/security/THREAT_MODEL.md) | DFDs, trust boundaries, assets, attack surfaces, STRIDE register, and residual risks |
| **Submission Deliverables** | [docs/](docs/) | Bundled copies of [Bruno/Postman exports](docs/bruno/), [Locust scripts](docs/performance/), and [GitHub Actions workflows](docs/workflows/) |
| **Contributing** | [CONTRIBUTING.md](CONTRIBUTING.md) | Branch workflow and repository conventions |

## Repository Layout

```text
monster-tamers/
├── compose.yaml              Root Compose entry point (includes backend/compose.yaml)
├── frontend/                 React 19 + TypeScript + Vite standalone frontend
├── backend/                  Java 21 + Spring Boot 4 microservices & Docker Compose
├── infrastructure/           TLS/secret bootstrap (tls-init), hardened Postgres Dockerfile & smoke test
├── tests/                    Bruno collections/exports (`tests/bruno/`) & Locust load tests (`tests/performance/`)
├── docs/                     Architecture SVG, OpenAPI YAML, backlog PDFs, security, OMB-report.pdf, performance report & submission copies (`bruno/`, `performance/`, `workflows/`)
├── .github/workflows/        GitHub Actions CI (backend, frontend, infrastructure)
└── README.md
```

## Architecture Overview

![Monster Tamers microservice architecture](docs/architecture/architecture.svg)

- **Gateway-only backend entry point:** The HTTPS **API Gateway**
  (`https://localhost:8080`) is the sole public backend entry point. Internal
  microservices and databases stay on the private `backend` Docker network and
  are never exposed publicly.
- **Six backend microservices:** `gateway-service`, `auth-service`,
  `player-service`, `monster-service`, `encounter-service`, and the internal-only
  stateless `simulator-service`.
- **Service-owned persistence:** Auth, Player, Monster, and Encounter each own a
  private PostgreSQL 17 container and Flyway schema over TLS (`sslmode=verify-full`).
- **Defense in depth:** Internal HTTP calls use mandatory Mutual TLS (mTLS),
  short-lived `SCOPE_internal` service JWTs, and Resilience4j circuit breakers;
  user sessions use short-lived in-memory JWT access tokens plus rotating
  `HttpOnly` / `Secure` / `SameSite=Strict` refresh cookies.
- **Independent backend & thin frontend:** The backend is fully functional and
  independently deployable without the frontend running; all business logic,
  validation, combat resolution, rewards, and progress updates execute
  server-side.

For module responsibilities, ports, and Gateway routes see
[backend/README.md](backend/README.md). For trust boundaries and security
controls see [docs/security/THREAT_MODEL.md](docs/security/THREAT_MODEL.md).

---

## Get Started

### Prerequisites & Exact Dependency Versions

| Tool / Runtime | Required Version | Used For |
|---|---|---|
| **Docker Desktop** (with Compose v2) | Latest stable | Building/running the HTTPS backend stack, `tls-init`, Locust, and Testcontainers |
| **Git** | Any modern version | Cloning and secret-hygiene checks |
| **Java (JDK)** | **21** (Temurin) | Running backend Maven builds/tests locally (Maven Wrapper `3.9.11` is bundled) |
| **Node.js / npm** | **24** | Launching the standalone frontend, running frontend checks, and Bruno CLI (`@usebruno/cli@2`) |
| **curl & jq** *(optional)* | Any modern version | Running `gameplay-smoke.sh`, Bruno `run.sh`, and Locust account seeding (on Windows use Git Bash or WSL) |

External dependencies are pinned to exact versions in
[backend/pom.xml](backend/pom.xml) (Spring Boot `4.1.1`, Resilience4j `2.3.0`,
SpotBugs `4.9.3.0`, FindSecBugs `1.14.0`), [frontend/package.json](frontend/package.json)
& `frontend/package-lock.json` (React `19.3.0`, TypeScript `5.9.3`, Vite `8.3.4`,
Vitest `5.0.4`), and multi-arch SHA-256 pinned Dockerfiles & Compose images
(`alpine:3.25.0`, `postgres:17.11-alpine`, `node:24.24.0-alpine`,
`maven:3.9.11-eclipse-temurin-21-alpine`, `locustio/locust:2.37.10`).

Verify local tools:

```bash
docker --version && git --version && java --version && node --version && npm --version
```

### 1. Clean Clone, Build & Run the Backend (`docker compose up`)

From a fresh clone, a single command from the repository root generates all
local TLS certificates/secrets automatically (via `tls-init`), builds the
backend images, and starts the full HTTPS microservices stack (first build takes
several minutes):

```bash
git clone <repository-url>
cd monster-tamers
docker compose up --build -d --wait
```

*(Root [compose.yaml](compose.yaml) sets `name: backend` and includes only
`backend/compose.yaml`, keeping the frontend completely decoupled. Running
`docker compose` from the root or `docker compose -f backend/compose.yaml`
targets the exact same Compose project.)*

On first startup, `tls-init` runs automatically as non-root (the image defaults
to `USER init`, UID 1000; Compose maps `LOCAL_UID`/`LOCAL_GID` to match host
bind-mount ownership, defaulting to `1000:1000`). UID 0 is rejected. No host
OpenSSL, `keytool`, or PowerShell is required. It generates git-ignored runtime
material under `infrastructure/runtime/` (skipping existing files on subsequent
restarts):

- Local development CA (`tls/ca.crt`, `tls/ca.key`), shared `tls/truststore.p12`,
  `tls/tls-password.txt`, and per-service/DB `server.p12` / `server.crt` certs
- Random 48-byte JWT signing secret (`jwt-secret.txt`)
- Random 32-byte AES-256-GCM email encryption key (`email-encryption-key.txt`)
- Four random per-database passwords (`db-passwords/{auth,player,monster,encounter}.txt`)
- Per-service least-privilege read-only mount directories (`mounts/<service>/{tls,secrets}/`, never containing `ca.key`)

No `.env` file is required for local runs (optional overrides such as SMTP mail
are documented in [backend/README.md](backend/README.md#environment-configuration)).

**Initial data:** Flyway automatically creates schemas and seeds **19 monster
species** (including boss-only `Frost Titan`) and **5 sequential encounters** on
startup. Newly confirmed accounts automatically receive a profile and 3 distinct
Level-1 starter monsters via the transactional outbox.

**Trust the local CA *(optional, recommended for browsers)*:** Import **only**
`infrastructure/runtime/tls/ca.crt` into your OS/browser trust store following
[infrastructure/tls/README.md](infrastructure/tls/README.md#trusting-the-local-ca-in-browsers-and-os-stores).

### 2. Verify Container Health & HTTPS Gateway

```bash
docker compose ps
curl -fsSL --cacert infrastructure/runtime/tls/ca.crt https://localhost:8080/actuator/health
```

*(On Windows PowerShell, after trusting `ca.crt`, you can also use
`Invoke-RestMethod https://localhost:8080/actuator/health`.)*

All 10 runtime containers should report `healthy`, and the Gateway health
endpoint should return `{"status":"UP"}`.

| Endpoint | Local Address |
|---|---|
| HTTPS API Gateway | `https://localhost:8080` |
| API base URL | `https://localhost:8080/api` |
| Gateway health | `https://localhost:8080/actuator/health` |
| Aggregated Swagger UI | `https://localhost:8080/swagger-ui.html` |
| Frontend (standalone Vite dev server) | `http://localhost:5173` |
| Frontend (standalone Docker HTTPS) | `https://localhost:3000` |

### 3. Launch the Frontend Separately (Connected to Localhost Gateway)

The backend runs independently without requiring the frontend. The frontend is
**not** part of `backend/compose.yaml` and never connects to the `backend`
Docker network. Launch it separately using either option below:

#### Option A — Standalone Vite Dev Server (`http://localhost:5173`)

1. Create `frontend/.env.local` (git-ignored):

   ```bash
   # macOS / Linux
   cat << 'EOF' > frontend/.env.local
   VITE_API_MODE=http
   VITE_GATEWAY_BASE_URL=
   VITE_API_BASE_URL=/api
   VITE_MOCK_LATENCY_MS=0
   EOF
   ```

   ```powershell
   # Windows (PowerShell)
   @"
   VITE_API_MODE=http
   VITE_GATEWAY_BASE_URL=
   VITE_API_BASE_URL=/api
   VITE_MOCK_LATENCY_MS=0
   "@ | Set-Content frontend\.env.local
   ```

2. Install dependencies and start the Vite frontend server:

   ```bash
   cd frontend
   npm ci
   npm run dev
   ```

3. Open `http://localhost:5173`. `frontend/vite.config.ts` proxies `/api`
   requests to `https://localhost:8080`, keeping cookies same-origin in local
   HTTP dev mode while communicating exclusively with the localhost HTTPS API
   Gateway.

#### Option B — Standalone Docker HTTPS Container (`https://localhost:3000`)

From the repository root (after `tls-init` has generated `infrastructure/runtime/tls/frontend/`):

```bash
docker compose -f frontend/compose.yaml up --build -d --wait
```

Open `https://localhost:3000`. The standalone Nginx container serves static SPA
assets only (outside the `backend` Docker network), and the browser calls
`https://localhost:8080/api` directly over HTTPS with Gateway CORS
(`allowCredentials: true`) and `SameSite=Strict` refresh cookies. See
[frontend/README.md](frontend/README.md) for `mock` mode and Docker details.

### 4. Register Your First Account

1. Open the frontend (`http://localhost:5173` or `https://localhost:3000`) and
   choose **Create account**.
2. Submit an email and password, then read the 6-digit confirmation code from
   `auth-service` logs (`MAIL_MODE=logging` is the local default):
   ```bash
   docker compose -f backend/compose.yaml logs -f auth-service
   ```
3. Enter the code on the confirmation page and log in. *(Press `Ctrl+C` to stop
   following logs.)*

For an API-only `curl` walkthrough, see [docs/api-example.md](docs/api-example.md).

### 5. Run the Main Tests & Checks

Run all commands from the repository root (unless noted). Full details and flags
live in each linked guide.

| Check | Command | Expected Outcome | Guide |
|---|---|---|---|
| **Backend tests + SAST** *(Docker required for Testcontainers)* | `cd backend && ./mvnw clean verify spotbugs:check` *(Windows: `.\mvnw.cmd`)* | All unit, Testcontainers, and SpotBugs + FindSecBugs checks pass | [backend/README.md](backend/README.md#build-and-verification) |
| **Frontend lint, tests, build & audit** | `cd frontend && npm ci && npm run lint && npm test && npm run build && npm audit --audit-level=high` | 0 lint/type errors, all Vitest suites pass, 0 high/critical npm vulns | [frontend/README.md](frontend/README.md#development) |
| **Bruno Gateway integration tests** | `./tests/bruno/run.sh gateway` | All valid (`2xx`) and invalid-input requests pass; HTML report in `tests/bruno/results/gateway.html` | [tests/bruno/README.md](tests/bruno/README.md) |
| **Bruno isolated component tests** | `docker compose -f backend/compose.yaml -f backend/compose.component-tests.yaml up --build -d --wait && ./tests/bruno/run.sh component` | Direct component tests against Auth, Player, Monster, and Encounter pass; report in `tests/bruno/results/component.html` | [tests/bruno/README.md](tests/bruno/README.md) |
| **End-to-end gameplay smoke test** | `./infrastructure/tests/gameplay-smoke.sh` | Registers 2 players, checks cross-account isolation, saves team, resolves battle via Gateway | [infrastructure/README.md](infrastructure/README.md#6-end-to-end-gameplay-smoke-test) |
| **Locust performance tests** | `GATEWAY_RATE_LIMIT_ENABLED=false docker compose -f backend/compose.yaml up -d gateway-service && ./tests/performance/create-accounts.sh 50 && docker compose -f backend/compose.yaml --profile performance run --rm locust` | 0% request failures; HTML & CSV reports in `tests/performance/results/` | [tests/performance/README.md](tests/performance/README.md) |
| **TLS, mTLS, DB-TLS & Trivy scans** | See verification & Trivy commands in guide | HTTPS/mTLS/PostgreSQL TLS active, plaintext & untrusted certs rejected, 0 fixable CRITICAL/HIGH image vulns | [infrastructure/README.md](infrastructure/README.md#runtime-and-security-verification) |
| **GitHub Actions CI** | Runs on push/PR (`backend-ci.yml`, `frontend-ci.yml`, `infrastructure-ci.yml`) | All verify and security-scan jobs green in GitHub Actions tab | [infrastructure/README.md](infrastructure/README.md#github-actions-ci-workflows) |

### Stop the System

```bash
# Stop backend containers and preserve database volumes
docker compose down

# Stop backend containers and delete all database volumes (clean slate)
docker compose down -v

# Stop standalone Docker frontend (if running)
docker compose -f frontend/compose.yaml down
```

---

## Recover and Reset

### Reset Database State (Keep Certificates & Secrets)

```bash
docker compose down -v --remove-orphans
docker compose up -d --wait
```

Flyway recreates all schemas and re-seeds the 19 monster species and 5
encounters cleanly.

### Full Reset (Regenerate Certificates & All Runtime Secrets)

```bash
docker compose down -v --remove-orphans
docker compose -f frontend/compose.yaml down --remove-orphans
rm -rf infrastructure/runtime
docker compose up --build -d --wait
```

> **Important:** After regenerating certificates, remove the old
> `Monster Tamers Local Development CA` from your OS/browser trust store before
> importing the new `ca.crt` (see
> [infrastructure/tls/README.md](infrastructure/tls/README.md#regenerating-the-ca-removing-the-old-entry)),
> and restart the standalone Docker frontend if you use Option B.

### Common Troubleshooting

| Symptom | Cause & Fix |
|---|---|
| Browser shows `SEC_ERROR_BAD_SIGNATURE` or cert mismatch | Certificates were regenerated while the old CA is still trusted. Delete the old CA entry and re-import `infrastructure/runtime/tls/ca.crt` ([TLS guide](infrastructure/tls/README.md#regenerating-the-ca-removing-the-old-entry)). |
| Standalone frontend fails health check after regenerating certs | Recreate the standalone frontend container (`docker compose -f frontend/compose.yaml down && docker compose -f frontend/compose.yaml up -d --wait`) so it mounts the newly generated certs. |
| `429 Too Many Requests` during Locust or repeated test runs | Gateway enforces `120 req/min` per IP by default. Temporarily restart Gateway with `GATEWAY_RATE_LIMIT_ENABLED=false` (remember to re-enable afterward). |
| Empty monster list immediately after confirming registration | Starter monsters are created asynchronously via the transactional outbox; wait 1–3 seconds and retry `GET /api/monsters`. |
| Port `3000`, `5173`, or `8080` already in use | Stop conflicting local processes or stale Compose containers (`docker compose down --remove-orphans`). |
| Component-test ports `8081–8084` still exposed | Bring down the override stack and restart with `docker compose up -d --wait`. |

---

## Security Hygiene

Never commit local secrets or generated runtime files:

- `backend/.env` and `frontend/.env.local`
- `infrastructure/runtime/` (`tls/`, `mounts/`, `jwt-secret.txt`, `email-encryption-key.txt`, `db-passwords/`)
- Any `*.key`, `*.p12`, CA private keys, truststores, or SMTP credentials

Each developer and reviewer generates their own local material automatically via
`tls-init` during `docker compose up`. If a secret is ever exposed in logs,
chat, or Git history, revoke and regenerate it immediately.