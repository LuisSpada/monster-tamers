# Backend

The backend uses Java 21, Maven, Spring Boot 4, and Docker Compose. It consists
of independently deployable microservices that communicate over HTTPS.

## Prerequisites

Local development requires:

- Java 21
- Docker Desktop (also required for Testcontainers during `mvnw verify`)
- Git

Host installations of OpenSSL, `keytool`, or PowerShell are **not** required to
generate local TLS certificates because the `tls-init` container in
`backend/compose.yaml` handles certificate generation inside Docker.

## Commands

Run the complete backend verification:

On macOS/Linux:
```bash
cd backend
./mvnw clean verify
```

On Windows (PowerShell):
```powershell
cd backend
.\mvnw.cmd clean verify
```

Run a single service directly without Docker (example: Gateway):

```bash
cd backend
./mvnw -pl gateway-service -am spring-boot:run
```

The default Maven and test configuration keeps server TLS disabled unless
`SERVER_SSL_ENABLED` is explicitly enabled. The Docker images and default
Compose stack enable TLS and require valid local certificate material.

Each service exposes `/actuator/health` and `/actuator/info`.

## Service ports

| Service | Port | Docker protocol | Host exposed |
|---|---:|---|---|
| Frontend (Nginx) | 8080 → 3000 | HTTPS (non-root, proxies `/api/` via HTTPS) | `https://localhost:3000` |
| Gateway Service | 8080 | HTTPS (one-way TLS edge, mTLS client downstream) | `https://localhost:8080` |
| Auth Service | 8081 | mTLS (HTTPS, `client-auth=need`) | No (private network) |
| Player Service | 8082 | mTLS (HTTPS, `client-auth=need`) | No (private network) |
| Monster Service | 8083 | mTLS (HTTPS, `client-auth=need`) | No (private network) |
| Encounter Service | 8084 | mTLS (HTTPS, `client-auth=need`) | No (private network) |
| Simulator Service | 8085 | mTLS (HTTPS, `client-auth=need`) | No (private network) |

Only the frontend (`3000`) and Gateway (`8080`) are published to the host by
`backend/compose.yaml`. Internal service ports and PostgreSQL containers are
available only on the private `backend` Docker network.

## Local TLS

The local Compose stack requires a private development certificate authority
and one certificate for each application service.

  `tls-init` creates:

  - one local development CA (`ca.crt` / `ca.key`)
  - one CA-signed certificate & PKCS#12 keystore per service and PostgreSQL container
  - one shared PKCS#12 truststore (`truststore.p12`)
  - one local TLS password file (`tls-password.txt`)
  - one random JWT signing secret (`infrastructure/runtime/jwt-secret.txt`)
  - one random AES-256-GCM email encryption key (`infrastructure/runtime/email-encryption-key.txt`)
  - four random per-DB password files (`infrastructure/runtime/db-passwords/{auth,player,monster,encounter}.txt`)

Generated material is written to:

```text
infrastructure/runtime/tls/
```

This directory is ignored by Git. Private keys, keystores, truststores, and
password files must never be committed.

### Generate local certificates

From the repository root:

```bash
docker compose -f backend/compose.yaml run --rm tls-init
```

`tls-init` generates the certificates and a random per-installation TLS password
on the first run and does nothing if they already exist. You can override the
password explicitly with the `TLS_PASSWORD` environment variable.

To regenerate existing certificate material, delete
`infrastructure/runtime/tls/` and run the `tls-init` command again.

### Trust the local CA

If you access the HTTPS Gateway or Swagger UI directly from your browser or
CLI (`https://localhost:8080`), install only the public CA certificate
`infrastructure/runtime/tls/ca.crt` into your OS trust store. Never install,
share, or commit `infrastructure/runtime/tls/ca.key`.

See the root [README.md](../README.md#trust-the-local-development-ca) for
Windows, macOS, and Linux trust-store commands (including replacing the CA
after regeneration).

### Verify generated material

Confirm that generated secrets are ignored by Git:

```bash
git check-ignore -v \
  infrastructure/runtime/tls/ca.key \
  infrastructure/runtime/tls/truststore.p12 \
  infrastructure/runtime/tls/tls-password.txt \
  infrastructure/runtime/tls/gateway-service/server.p12
```

Optionally inspect the Gateway certificate (requires `openssl` on the host):

```bash
openssl x509 \
  -in infrastructure/runtime/tls/gateway-service/server.crt \
  -noout -subject -issuer -dates -ext subjectAltName
```

The Gateway certificate includes `DNS:gateway-service`, `DNS:localhost`, and
`IP Address:127.0.0.1`. Each internal service certificate contains its Docker
Compose DNS name, `localhost`, and `127.0.0.1`.

## Backend environment configuration

`backend/compose.yaml` defines local development defaults for all database
and mail variables, so a `.env` file is optional for standard local runs. The
JWT signing secret is not configured here: `tls-init` generates it per
installation.

To override defaults (for example, custom passwords or SMTP delivery), copy
the example file:

```bash
cp backend/.env.example backend/.env
```

Edit `backend/.env` locally and pass `--env-file backend/.env` to Docker
Compose commands. `backend/.env` is ignored by Git and must never be committed.

Avoid sharing the output of `docker compose --env-file backend/.env -f backend/compose.yaml config`,
as it prints interpolated secrets. Use `config --services` when only the
service list is needed:

```bash
docker compose -f backend/compose.yaml config --services
```

## Container images

Build individual backend images from the `backend/` directory:

```bash
docker build -f gateway-service/Dockerfile -t monster-tamers-gateway .
docker build -f auth-service/Dockerfile -t monster-tamers-auth .
docker build -f player-service/Dockerfile -t monster-tamers-player .
docker build -f monster-service/Dockerfile -t monster-tamers-monster .
docker build -f encounter-service/Dockerfile -t monster-tamers-encounter .
docker build -f simulator-service/Dockerfile -t monster-tamers-simulator .
```

The runtime images:

- run as the non-root `app` user
- enable HTTPS
- read the TLS password from a Docker secret (`/run/secrets/tls_password`)
- mount certificate material read-only at runtime under `/run/tls/`
- validate HTTPS health checks using the local CA

Certificate material is never copied into the images.

## Local Compose stack

Generate the TLS material and start the full stack from the repository root:

```bash
docker compose -f backend/compose.yaml run --rm tls-init && \
docker compose -f backend/compose.yaml up --build -d --wait
```

Inspect service status:

```bash
docker compose -f backend/compose.yaml ps
```

Expected running services:

```text
frontend
gateway-service
auth-service
player-service
monster-service
encounter-service
simulator-service
postgres
player-postgres
monster-postgres
encounter-postgres
```

All six Spring Boot services and all four PostgreSQL containers should report
`healthy`.

### Check Gateway health

On macOS/Linux:
```bash
curl -fsSL https://localhost:8080/actuator/health
```

On Windows (PowerShell):
```powershell
Invoke-RestMethod https://localhost:8080/actuator/health
```

Expected status: `UP`.

Plain HTTP should be rejected on port `8080` because it expects TLS:

```bash
curl -fsS http://localhost:8080/actuator/health || echo "Plain HTTP rejected as expected"
```

### Check internal HTTPS health

Verify that internal containers trust the local CA and can reach each other
over HTTPS:

```bash
# Gateway -> Auth Service
docker compose -f backend/compose.yaml exec gateway-service \
  wget --ca-certificate=/run/tls/ca.crt --spider --no-verbose \
  https://auth-service:8081/actuator/health

# Auth Service -> Player Service
docker compose -f backend/compose.yaml exec auth-service \
  wget --ca-certificate=/run/tls/ca.crt --spider --no-verbose \
  https://player-service:8082/actuator/health

# Player Service -> Monster Service
docker compose -f backend/compose.yaml exec player-service \
  wget --ca-certificate=/run/tls/ca.crt --spider --no-verbose \
  https://monster-service:8083/actuator/health

# Encounter Service -> Simulator Service
docker compose -f backend/compose.yaml exec encounter-service \
  wget --ca-certificate=/run/tls/ca.crt --spider --no-verbose \
  https://simulator-service:8085/actuator/health
```

Each successful command reports an HTTP `200` response.

### Check Gateway routes & OpenAPI

On macOS/Linux:
```bash
curl -fsSL https://localhost:8080/docs/auth/v3/api-docs
curl -fsSL https://localhost:8080/docs/players/v3/api-docs
curl -fsSL https://localhost:8080/docs/monsters/v3/api-docs
curl -fsSL https://localhost:8080/docs/encounters/v3/api-docs
```

On Windows (PowerShell):
```powershell
Invoke-RestMethod https://localhost:8080/docs/auth/v3/api-docs
Invoke-RestMethod https://localhost:8080/docs/players/v3/api-docs
Invoke-RestMethod https://localhost:8080/docs/monsters/v3/api-docs
Invoke-RestMethod https://localhost:8080/docs/encounters/v3/api-docs
```

Successful responses confirm that the Gateway trusts internal service
certificates and can route over HTTPS. Aggregated Swagger UI is available at
`https://localhost:8080/swagger-ui.html`, and committed OpenAPI snapshots live
in [docs/openapi/](../docs/openapi/).

### View logs

```bash
# All services
docker compose -f backend/compose.yaml logs -f

# Single service (e.g., Auth Service confirmation codes)
docker compose -f backend/compose.yaml logs -f auth-service

# Recent logs without following
docker compose -f backend/compose.yaml logs simulator-service --tail 200
```

### Stop the stack

Stop the stack while preserving database volumes:

```bash
docker compose -f backend/compose.yaml down
```

Remove containers and database volumes (permanently deletes local database
data):

```bash
docker compose -f backend/compose.yaml down -v
```

## Gateway routes

The public Gateway is available at `https://localhost:8080`:

| Gateway route | Internal HTTPS target |
|---|---|
| `/api/auth/**` | `https://auth-service:8081` |
| `/api/players/**` | `https://player-service:8082` |
| `/api/monsters/**` | `https://monster-service:8083` |
| `/api/encounters/**` | `https://encounter-service:8084` |
| `/docs/{service}/v3/api-docs` | Routed `/v3/api-docs` for `auth`, `players`, `monsters`, `encounters` |

Simulator Service has no public Gateway route. Internal endpoints under
`/internal/**` are never routed publicly through the Gateway.

## Service-to-service TLS

Active internal HTTPS connections over the private `backend` Docker network:

```text
Frontend (Nginx)  -> Gateway Service
Gateway Service   -> Auth Service
Gateway Service   -> Player Service
Gateway Service   -> Monster Service
Gateway Service   -> Encounter Service
Auth Service      -> Player Service
Player Service    -> Monster Service
Player Service    -> Encounter Service
Encounter Service -> Monster Service
Encounter Service -> Simulator Service
```

Internal clients:

- validate the local or deployment CA via the shared truststore
- keep hostname verification enabled
- do not use trust-all certificate managers
- do not disable certificate validation

TLS secures transport and server identity, while service-to-service
authorization on `/internal/**` is enforced via short-lived HS256 service JWTs
(see [Service-to-service JWT authentication](#service-to-service-jwt-authentication)).

## Frontend connection

- **Docker stack (default):** Open `http://localhost:3000`. The `frontend`
  Nginx container proxies `/api/` to `https://gateway-service:8080` while
  verifying `/run/tls/ca.crt`.
- **Vite dev server (hot reload):** Create `frontend/.env.local` with:

```dotenv
VITE_API_MODE=http
VITE_GATEWAY_BASE_URL=
VITE_API_BASE_URL=/api
VITE_MOCK_LATENCY_MS=0
```

Leave `VITE_GATEWAY_BASE_URL` empty so the browser sends relative `/api`
requests to `http://localhost:5173`, which `frontend/vite.config.ts` proxies to
`https://localhost:8080`. Keeping requests same-origin ensures
`SameSite=Strict` refresh cookies work identically in development and Docker.
The Gateway still allows `http://localhost:5173` and `http://localhost:3000` in
its CORS configuration with `allowCredentials: true`.

## Authentication & security

### JWT access tokens & rotating refresh cookies

- **Access tokens**: Short-lived signed JWTs (`JWT_ACCESS_TOKEN_TTL`, default
  `15m`) returned in the login and refresh response bodies and validated by
  downstream services to scope queries and mutations to the authenticated
  account.
- **Refresh tokens**: 256-bit opaque tokens stored as SHA-256 hashes in
  PostgreSQL (`auth_refresh_token`) and delivered exclusively via an
  `HttpOnly`, `Secure`, `SameSite=Strict`, `Path=/api/auth` cookie
  (`POST /api/auth/refresh`).
- **Rotation & replay protection**: Every refresh rotates the token
  (single-use). Reusing a revoked refresh token triggers replay protection and
  revokes all active refresh tokens for that account.
- **Logout**: `POST /api/auth/logout` revokes the current refresh session
  server-side and clears the cookie (idempotent).

### Service-to-service JWT authentication

- **Internal endpoints (`/internal/**`)**: Protected in `shared-web`
  (`JwtSecurityAutoConfiguration`) by requiring `SCOPE_internal`. Requests
  without a token receive `401 Unauthorized`; requests with a regular user
  access token receive `403 Forbidden`.
- **Service tokens**: Calling services (`auth-service`, `player-service`,
  `encounter-service`) mint a fresh 60-second HS256 JWT per outgoing internal
  request via `ServiceTokenIssuer` / `ServiceTokenInterceptor` using the shared
  `JWT_SECRET`, with `sub` set to `spring.application.name` and `scope=internal`.

Relevant `auth-service` environment variables:

| Variable | Default |
|---|---|
| `JWT_ACCESS_TOKEN_TTL` | `15m` |
| `REFRESH_TOKEN_TTL` | `30d` |
| `REFRESH_TOKEN_COOKIE_NAME` | `refresh_token` |
| `REFRESH_TOKEN_COOKIE_PATH` | `/api/auth` |
| `REFRESH_TOKEN_COOKIE_SECURE` | `true` |
| `REFRESH_TOKEN_COOKIE_SAME_SITE` | `Strict` |

### Login brute-force protection

`POST /api/auth/login` limits failed login attempts per normalized email using
in-memory Bucket4j buckets, returning `429` (`auth.too_many_login_attempts`)
when the limit is exceeded.

| Variable | Default |
|---|---|
| `LOGIN_ATTEMPTS_MAX` | `5` |
| `LOGIN_ATTEMPTS_REFILL_DURATION` | `15m` |
| `LOGIN_ATTEMPTS_MAX_BUCKETS` | `10000` |

## Confirmation email delivery

Auth Service supports two confirmation-email delivery modes:

- `logging`
- `smtp`

The mode is selected with:

```dotenv
MAIL_MODE=logging
```

### Logging mode

Logging mode is the default for local development:

```dotenv
MAIL_MODE=logging
```

The recipient, confirmation code and registration ID are written to the Auth Service logs.

Inspect the generated code with:

```powershell
docker compose `
  --env-file backend/.env `
  -f backend/compose.yaml `
  logs -f auth-service
```

Logging mode exposes confirmation codes in logs. Do not use logging mode in production.

### SMTP mode

Enable provider-neutral SMTP delivery with:

```dotenv
MAIL_MODE=smtp
MAIL_HOST=smtp.example.com
MAIL_PORT=587
MAIL_USERNAME=smtp-user
MAIL_PASSWORD=smtp-password
MAIL_FROM=no-reply@example.com
MAIL_SMTP_AUTH=true
MAIL_STARTTLS=true
MAIL_CONNECTION_TIMEOUT_MS=5000
MAIL_READ_TIMEOUT_MS=5000
MAIL_WRITE_TIMEOUT_MS=5000
```

The SMTP implementation can be configured for providers such as Mailtrap, Brevo, SendGrid SMTP and Amazon SES SMTP.

Auth Service fails during startup when SMTP mode is enabled and required configuration is missing or invalid.

Required SMTP configuration:

| Variable | Requirement |
|---|---|
| `MAIL_HOST` | Required in SMTP mode |
| `MAIL_PORT` | Valid port from 1 to 65535; defaults to 587 |
| `MAIL_FROM` | Required in SMTP mode |
| `MAIL_USERNAME` | Required when SMTP authentication is enabled |
| `MAIL_PASSWORD` | Required when SMTP authentication is enabled |

Optional transport settings:

| Variable | Default |
|---|---:|
| `MAIL_SMTP_AUTH` | `true` |
| `MAIL_STARTTLS` | `true` |
| `MAIL_CONNECTION_TIMEOUT_MS` | `5000` |
| `MAIL_READ_TIMEOUT_MS` | `5000` |
| `MAIL_WRITE_TIMEOUT_MS` | `5000` |

All timeout values use milliseconds and must be greater than zero.

When SMTP authentication is disabled, empty credentials are allowed:

```dotenv
MAIL_MODE=smtp
MAIL_HOST=localhost
MAIL_PORT=1025
MAIL_FROM=no-reply@localhost
MAIL_SMTP_AUTH=false
MAIL_STARTTLS=false
```

This configuration is suitable for a local SMTP test server such as Mailpit.

### SMTP credentials

Never commit real SMTP credentials to Git.

Copy the example file:

```powershell
Copy-Item backend/.env.example backend/.env
```

Then edit `backend/.env` locally.

Ensure `.env` remains ignored:

```powershell
git check-ignore -v backend/.env
git status --short
```

For production, inject SMTP credentials through the deployment platform's secret storage instead of keeping credentials in source-controlled files.

If a credential appears in terminal output, chat, a pull request or source control, revoke it and generate a new credential immediately.

### Delivery failure behavior

Confirmation-email delivery occurs after the registration transaction commits.

If SMTP delivery fails:

- The pending registration remains stored.
- The registration transaction is not rolled back.
- The delivery failure is logged.
- The confirmation code is not included in the SMTP failure log.
- Auth Service does not fall back to logging mode.
- No automatic retry is performed.

Retries and resend-code endpoints should be implemented separately.

## Databases

PostgreSQL is private to the backend network.

Auth, Player, Monster and Encounter Services own separate databases and named volumes:

| Service | Database | Volume |
|---|---|---|
| Auth Service | `monster_tamers_auth` | `auth-postgres-data` |
| Player Service | `monster_tamers_player` | `player-postgres-data` |
| Monster Service | `monster_tamers_monster` | `monster-postgres-data` |
| Encounter Service | `monster_tamers_encounter` | `encounter-postgres-data` |

Services must not read another service's database tables.

The default passwords are intended for local development only and must be replaced outside local development.

The current local TLS work secures HTTP communication between application services. PostgreSQL TLS requires separate database-specific certificate and client configuration.

## Modules

| Module | Responsibility |
|---|---|
| `gateway-service` | Public HTTPS entry point, CORS, API routing, `X-Correlation-Id` propagation, security audit logging, and aggregated Swagger UI |
| `auth-service` | Registration, confirmation email, login throttling, JWT issuance, rotating refresh cookies, logout, and auth security audit logging |
| `player-service` | Player profiles and composed player progress (aggregating Monster and Encounter data) |
| `monster-service` | Monster species catalogue, owned collections, teams, XP/level-ups, stat-point upgrades, and egg hatching |
| `encounter-service` | Encounter catalogue, battle orchestration, persisted battle history, and reward coordination |
| `simulator-service` | Internal battle simulation engine (no public Gateway route) |
| `shared-contracts` | Framework-light shared DTOs, contracts, and structured `SecurityAuditLogger` |
| `shared-web` | Shared Spring MVC, security, and error-handling infrastructure |
| `shared-outbox` | Shared transactional outbox infrastructure for reliable event publication |

Service modules do not depend on another service's implementation module.

## Migrations

Flyway migrations are service-owned and live under:

```text
{service}-service/src/main/resources/db/migration/{service}/
```

For example, `auth-service/src/main/resources/db/migration/auth/`.

## Validation

Run focused Auth Service tests:

```bash
cd backend
./mvnw -pl auth-service -am clean test
```

Run complete backend verification (Docker Desktop must be running for
Testcontainers):

```bash
cd backend
./mvnw clean verify
```

*(On Windows PowerShell, use `.\mvnw.cmd` instead of `./mvnw`.)*

Validate the Compose service inventory without printing interpolated secrets:

```bash
docker compose -f backend/compose.yaml config --services
```

Build a single service image (example: `auth-service`):

```bash
docker compose -f backend/compose.yaml build auth-service
```

Start and validate the complete HTTPS stack:

```bash
docker compose -f backend/compose.yaml run --rm tls-init && \
docker compose -f backend/compose.yaml up --build -d --wait
docker compose -f backend/compose.yaml ps
curl -fsSL https://localhost:8080/actuator/health
```

Check that generated TLS secrets are not tracked by Git:

On macOS/Linux:
```bash
git ls-files | grep -E "runtime/tls|\.p12$|\.key$|tls-password"
```

On Windows (PowerShell):
```powershell
git ls-files | Select-String "runtime/tls|\.p12$|\.key$|tls-password"
```

The command should produce no output.