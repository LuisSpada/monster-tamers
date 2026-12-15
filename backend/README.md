# Backend

The Monster Tamers backend is a multi-module Maven project built with **Java 21**,
**Maven Wrapper `3.9.11`**, **Spring Boot `4.1.1`**, **Flyway**, **PostgreSQL 17**,
**Resilience4j `2.3.0`**, and **SpotBugs `4.9.3.0` + FindSecBugs `1.14.0`**.

- For clean-clone setup and starting/stopping the Compose stack, see the root
  [README.md](../README.md).
- For TLS certificate/secret generation (`tls-init`) and CA trust, see
  [infrastructure/tls/README.md](../infrastructure/tls/README.md).
- For HTTPS/mTLS/PostgreSQL-TLS runtime verification, smoke tests, and CI, see
  [infrastructure/README.md](../infrastructure/README.md).

---

## Modules

| Module | Responsibility |
|---|---|
| `gateway-service` | Public HTTPS entry point, CORS, API routing, per-IP rate limiting, per-service circuit breakers, `X-Correlation-Id` propagation, security audit logging, and aggregated Swagger UI |
| `auth-service` | Registration, confirmation email (`logging` / `smtp`), login throttling, AES-256-GCM email encryption, JWT issuance, rotating refresh cookies, logout, and auth security audit logging |
| `player-service` | Player profiles and composed player progress (aggregating Monster and Encounter data) |
| `monster-service` | Monster species catalogue, owned collections, teams, XP/level-ups, stat-point upgrades, and egg hatching |
| `encounter-service` | Encounter catalogue, battle orchestration, persisted battle history, and reward coordination |
| `simulator-service` | Internal stateless battle simulation engine (no public Gateway route) |
| `shared-contracts` | Framework-light shared DTOs, contracts, and structured `SecurityAuditLogger` |
| `shared-web` | Shared Spring MVC, OAuth2 Resource Server JWT security, mTLS/resilient `RestClient`, and RFC 9457 Problem Details error handling |
| `shared-outbox` | Shared transactional outbox infrastructure for reliable cross-service onboarding |

Service modules do not depend on another service's implementation module.

---

## Build and Verification

Requires **Java 21** and **Docker Desktop** (for PostgreSQL Testcontainers).

Run full backend verification (unit tests, Testcontainers integration tests, and
SpotBugs + FindSecBugs static security analysis):

```bash
# macOS / Linux
cd backend
./mvnw clean verify spotbugs:check
```

```powershell
# Windows (PowerShell)
cd backend
.\mvnw.cmd clean verify spotbugs:check
```

Run tests for a single service and its shared dependencies (example: `auth-service`):

```bash
cd backend
./mvnw -pl auth-service -am clean verify
```

Run a single service locally without Docker (example: Gateway):

```bash
cd backend
./mvnw -pl gateway-service -am spring-boot:run
```

> Local Maven runs keep `SERVER_SSL_ENABLED=false` unless explicitly enabled.
> Docker images and `backend/compose.yaml` enforce HTTPS/mTLS and require
> generated runtime material from `tls-init`.

Each service exposes `/actuator/health` and `/actuator/info`.

---

## Service Ports & Gateway Routes

| Service | Port | Docker Protocol | Host Exposed |
|---|---:|---|---|
| `gateway-service` | `8080` | HTTPS (one-way TLS edge, mTLS client downstream) | `https://localhost:8080` |
| `auth-service` | `8081` | mTLS (`server.ssl.client-auth=need`) | Private `backend` network |
| `player-service` | `8082` | mTLS (`server.ssl.client-auth=need`) | Private `backend` network |
| `monster-service` | `8083` | mTLS (`server.ssl.client-auth=need`) | Private `backend` network |
| `encounter-service` | `8084` | mTLS (`server.ssl.client-auth=need`) | Private `backend` network |
| `simulator-service` | `8085` | mTLS (`server.ssl.client-auth=need`) | Private `backend` network |

### Public Gateway Routes (`https://localhost:8080`)

| Gateway Route | Internal HTTPS Target |
|---|---|
| `/api/auth/**` | `https://auth-service:8081` |
| `/api/players/**` | `https://player-service:8082` |
| `/api/monsters/**` | `https://monster-service:8083` |
| `/api/encounters/**` | `https://encounter-service:8084` |
| `/docs/{service}/v3/api-docs` | Routed `/v3/api-docs` for `auth`, `players`, `monsters`, `encounters` |

`simulator-service` has no public Gateway route, and `/internal/**` endpoints
are never routed publicly through the Gateway. Aggregated Swagger UI is served
at `https://localhost:8080/swagger-ui.html`; committed OpenAPI snapshots live in
[docs/openapi/](../docs/openapi/).

### Internal Service-to-Service Calls

```text
gateway-service   -> auth-service, player-service, monster-service, encounter-service
auth-service      -> player-service
player-service    -> monster-service, encounter-service
encounter-service -> monster-service, simulator-service
```

All internal calls validate the CA via `truststore.p12`, present their service's
`server.p12` client certificate (mTLS), and carry a 60-second `SCOPE_internal`
service JWT. See [infrastructure/README.md](../infrastructure/README.md#3-verify-internal-mtls)
to verify mTLS and [docs/security/THREAT_MODEL.md](../docs/security/THREAT_MODEL.md)
for the security architecture.

---

## Databases & Migrations

Each stateful service owns a private PostgreSQL 17 database and Docker volume.
Services never read another service's database tables.

| Service | Database | Docker Volume | Secret File |
|---|---|---|---|
| `auth-service` | `monster_tamers_auth` | `auth-postgres-data` | `infrastructure/runtime/db-passwords/auth.txt` |
| `player-service` | `monster_tamers_player` | `player-postgres-data` | `infrastructure/runtime/db-passwords/player.txt` |
| `monster-service` | `monster_tamers_monster` | `monster-postgres-data` | `infrastructure/runtime/db-passwords/monster.txt` |
| `encounter-service` | `monster_tamers_encounter` | `encounter-postgres-data` | `infrastructure/runtime/db-passwords/encounter.txt` |

All four PostgreSQL instances run with `ssl=on` and dedicated CA-signed server
certificates; all JDBC connections enforce
`sslmode=verify-full&sslrootcert=/run/tls/ca.crt`.

Flyway migrations are service-owned and live under:

```text
{service}-service/src/main/resources/db/migration/{service}/
```

---

## Environment Configuration

`backend/compose.yaml` provides sensible local defaults, and `tls-init`
generates all required secrets (`tls_password`, `jwt_secret`,
`email_encryption_key`, and per-DB passwords), so a `backend/.env` file is
**optional** for standard local runs.

To override Compose-wired defaults (such as database names/users, `MAIL_*`
settings, or Gateway rate-limit variables), copy the template and pass
`--env-file backend/.env` to Compose:

```bash
cp backend/.env.example backend/.env
```

`backend/.env` is ignored by Git and must never be committed. Note that
`backend/.env.example` provides the database and `MAIL_*` variables; Gateway
rate-limit variables can also be added to `backend/.env` or exported in the
shell before invoking Compose.

### Auth, Session & Rate-Limit Variables

The `gateway-service` rate-limit variables below are wired through
`backend/compose.yaml` and can be overridden via `--env-file backend/.env` or
environment variables. The `auth-service` session, JWT, and login-throttling
variables are read by `auth-service/src/main/resources/application.yml` (used
when running `auth-service` directly on a local JVM; `backend/compose.yaml`
does not forward them and uses the defaults below):

| Service | Variable | Default |
|---|---|---|
| `gateway-service` | `GATEWAY_RATE_LIMIT_ENABLED` | `true` |
| `gateway-service` | `GATEWAY_RATE_LIMIT_CAPACITY` | `120` |
| `gateway-service` | `GATEWAY_RATE_LIMIT_REFILL_DURATION` | `1m` |
| `auth-service` | `JWT_ACCESS_TOKEN_TTL` | `15m` |
| `auth-service` | `REFRESH_TOKEN_TTL` | `30d` |
| `auth-service` | `REFRESH_TOKEN_COOKIE_NAME` | `refresh_token` |
| `auth-service` | `REFRESH_TOKEN_COOKIE_PATH` | `/api/auth` |
| `auth-service` | `REFRESH_TOKEN_COOKIE_SECURE` | `true` |
| `auth-service` | `REFRESH_TOKEN_COOKIE_SAME_SITE` | `Strict` |
| `auth-service` | `LOGIN_ATTEMPTS_MAX` | `5` |
| `auth-service` | `LOGIN_ATTEMPTS_REFILL_DURATION` | `15m` |
| `auth-service` | `LOGIN_ATTEMPTS_MAX_BUCKETS` | `10000` |

### Confirmation Email Delivery (`MAIL_MODE`)

`auth-service` supports two confirmation-email modes:

- **`MAIL_MODE=logging` (default):** writes the recipient, registration ID, and
  6-digit confirmation code to `auth-service` logs (`docker compose logs -f auth-service`).
  Intended strictly for local development and CI—never use in production.
- **`MAIL_MODE=smtp`:** sends confirmation emails through any provider-neutral
  SMTP server (Mailtrap, Brevo, SendGrid, SES, or local Mailpit). `auth-service`
  fails fast at startup if required SMTP variables are missing or invalid.

| Variable | Requirement / Default (`MAIL_MODE=smtp`) |
|---|---|
| `MAIL_HOST` | Required |
| `MAIL_PORT` | `587` (valid range `1–65535`) |
| `MAIL_FROM` | Required |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | Required when `MAIL_SMTP_AUTH=true` (optional when `false`, e.g. Mailpit on port `1025`) |
| `MAIL_SMTP_AUTH` | `true` |
| `MAIL_STARTTLS` | `true` |
| `MAIL_CONNECTION_TIMEOUT_MS` / `MAIL_READ_TIMEOUT_MS` / `MAIL_WRITE_TIMEOUT_MS` | `5000` (must be `> 0`) |

**SMTP delivery failure behavior:** Confirmation email delivery runs after the
registration transaction commits. On SMTP failure, the pending registration
remains stored, the error is logged **without** the confirmation code, and
`auth-service` does **not** fall back to `logging` mode or auto-retry.

---

## Building Individual Container Images

From `backend/`:

```bash
docker build -f gateway-service/Dockerfile -t monster-tamers-gateway .
docker build -f auth-service/Dockerfile -t monster-tamers-auth .
docker build -f player-service/Dockerfile -t monster-tamers-player .
docker build -f monster-service/Dockerfile -t monster-tamers-monster .
docker build -f encounter-service/Dockerfile -t monster-tamers-encounter .
docker build -f simulator-service/Dockerfile -t monster-tamers-simulator .
```

All backend images run as the non-root `app` user on a SHA-pinned
`alpine:3.25.0` base with `openjdk21-jre-headless` (built via SHA-pinned
`maven:3.9.11-eclipse-temurin-21-alpine`), mount TLS material read-only under
`/run/tls/` and secrets under `/run/secrets/`, and never bake keys or secrets
into image layers.
