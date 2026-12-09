# Threat Model – Monster Tamers

## Assumptions checked against the current system

- Frontend runs in a browser and talks only to the API Gateway (via Nginx `/api/` proxy in Docker and Vite `/api` proxy in local dev so `SameSite=Strict` cookies remain same-origin).
- Gateway Service is the single public backend entry point.
- All backend service-to-service communication uses HTTPS/TLS with the trust stores configured in `compose.yaml`.
- Auth Service owns registration, confirmation, login (with per-email Bucket4j rate limiting), refresh-token rotation/replay protection, and logout revocation.
- Each business service owns its own database.

## Data Flow Diagram (DFD)

```mermaid
flowchart LR
    User[Player Browser]

    subgraph TB1["Trust Boundary 1: Internet / User Device"]
        User
    end

    subgraph TB2["Trust Boundary 2: Application Services"]
        Frontend[Frontend]
        Gateway[Gateway Service]
        Auth[Auth Service]
        Player[Player Service]
        Monster[Monster Service]
        Encounter[Encounter Service]
        Simulator[Simulator Service]
    end

    subgraph TB3["Trust Boundary 3: Data Stores"]
        AuthDB[(Auth PostgreSQL)]
        PlayerDB[(Player PostgreSQL)]
        MonsterDB[(Monster PostgreSQL)]
        EncounterDB[(Encounter PostgreSQL)]
    end

    User -->|"1 HTTPS"| Frontend
    Frontend -->|"2 HTTPS + JWT"| Gateway

    Gateway -->|"3 HTTPS"| Auth
    Gateway -->|"4 HTTPS + JWT"| Player
    Gateway -->|"5 HTTPS + JWT"| Monster
    Gateway -->|"6 HTTPS + JWT"| Encounter

    Auth -->|"7 HTTPS"| Player
    Player -->|"8 HTTPS"| Monster
    Player -->|"8a HTTPS"| Encounter
    Encounter -->|"9 HTTPS"| Monster
    Encounter -->|"10 HTTPS"| Simulator

    Auth -->|"11 JDBC + DB credentials"| AuthDB
    Player -->|"12 JDBC + DB credentials"| PlayerDB
    Monster -->|"13 JDBC + DB credentials"| MonsterDB
    Encounter -->|"14 JDBC + DB credentials"| EncounterDB
```

## Data Flow Review

| # | Source | Destination | Transport | Purpose |
|---|---|---|---|---|
| 1 | User | Frontend | HTTPS | Load UI |
| 2 | Frontend | Gateway | HTTPS + JWT | API requests |
| 3 | Gateway | Auth Service | HTTPS/TLS | Login, registration, confirmation |
| 4 | Gateway | Player Service | HTTPS/TLS + JWT | Player profile |
| 5 | Gateway | Monster Service | HTTPS/TLS + JWT | Collection, species catalogue, and teams |
| 6 | Gateway | Encounter Service | HTTPS/TLS + JWT | Encounters and battles |
| 7 | Auth Service | Player Service | HTTPS/TLS | Create player after registration |
| 8 | Player Service | Monster Service | HTTPS/TLS | Initialize collection and read the collection summary |
| 8a | Player Service | Encounter Service | HTTPS/TLS | Read the encounter progress summary |
| 9 | Encounter Service | Monster Service | HTTPS/TLS | Load battle monsters and grant battle experience |
| 10 | Encounter Service | Simulator Service | HTTPS/TLS | Execute battle simulation |
| 11 | Auth Service | Auth PostgreSQL | JDBC | Accounts and credentials |
| 12 | Player Service | Player PostgreSQL | JDBC | Player profile data |
| 13 | Monster Service | Monster PostgreSQL | JDBC | Monsters and teams |
| 14 | Encounter Service | Encounter PostgreSQL | JDBC | Encounter progress and battle history |

## Detailed Data Flow Diagram: Individual API Calls

This version expands the aggregated flows above. Each currently active HTTP
operation is represented by its own arrow. Every operation is backed by the real
services; none remain mock-backed in the frontend.

```mermaid
flowchart LR
    User[Player Browser]

    subgraph TB1["Trust Boundary 1: Internet / User Device"]
        User
        Frontend[Frontend]
    end

    subgraph TB2["Trust Boundary 2: Application Services"]
        Gateway[Gateway Service]
        Auth[Auth Service]
        Player[Player Service]
        Monster[Monster Service]
        Encounter[Encounter Service]
        Simulator[Simulator Service]
    end

    subgraph TB3["Trust Boundary 3: Data Stores"]
        AuthDB[(Auth PostgreSQL)]
        PlayerDB[(Player PostgreSQL)]
        MonsterDB[(Monster PostgreSQL)]
        EncounterDB[(Encounter PostgreSQL)]
    end

    User -->|"1 HTTPS: load and use UI"| Frontend

    Frontend -->|"2 POST /api/auth/login"| Gateway
    Gateway -->|"3 POST /api/auth/login"| Auth

    Frontend -->|"4 POST /api/auth/registrations"| Gateway
    Gateway -->|"5 POST /api/auth/registrations"| Auth

    Frontend -->|"6 POST /api/auth/registrations/{registrationId}/confirmation"| Gateway
    Gateway -->|"7 POST /api/auth/registrations/{registrationId}/confirmation"| Auth

    Frontend -->|"7a POST /api/auth/refresh + HttpOnly cookie"| Gateway
    Gateway -->|"7b POST /api/auth/refresh + HttpOnly cookie"| Auth

    Frontend -->|"7c POST /api/auth/logout + HttpOnly cookie"| Gateway
    Gateway -->|"7d POST /api/auth/logout + HttpOnly cookie"| Auth    

    Frontend -->|"8 GET /api/monsters + JWT"| Gateway
    Gateway -->|"9 GET /api/monsters + JWT"| Monster

    Frontend -->|"10 GET /api/monsters/species + JWT"| Gateway
    Gateway -->|"11 GET /api/monsters/species + JWT"| Monster

    Frontend -->|"12 GET /api/monsters/team + JWT"| Gateway
    Gateway -->|"13 GET /api/monsters/team + JWT"| Monster

    Frontend -->|"14 PUT /api/monsters/team + JWT"| Gateway
    Gateway -->|"15 PUT /api/monsters/team + JWT"| Monster

    Frontend -->|"16 GET /api/encounters + JWT"| Gateway
    Gateway -->|"17 GET /api/encounters + JWT"| Encounter

    Frontend -->|"18 GET /api/encounters/{encounterId} + JWT"| Gateway
    Gateway -->|"19 GET /api/encounters/{encounterId} + JWT"| Encounter

    Frontend -->|"20 POST /api/encounters/{encounterId}/battles + JWT"| Gateway
    Gateway -->|"21 POST /api/encounters/{encounterId}/battles + JWT"| Encounter

    Frontend -->|"22 GET /api/players/me/progress + JWT"| Gateway
    Gateway -->|"23 GET /api/players/me/progress + JWT"| Player

    Frontend -->|"24 GET /api/monsters/{monsterId} + JWT"| Gateway
    Gateway -->|"25 GET /api/monsters/{monsterId} + JWT"| Monster

    Frontend -->|"26 POST /api/monsters/{monsterId}/stat-points + JWT"| Gateway
    Gateway -->|"27 POST /api/monsters/{monsterId}/stat-points + JWT"| Monster

    Frontend -->|"28 GET /api/encounters/battles + JWT"| Gateway
    Gateway -->|"29 GET /api/encounters/battles + JWT"| Encounter

    Frontend -->|"30 GET /api/encounters/battles/{battleId} + JWT"| Gateway
    Gateway -->|"31 GET /api/encounters/battles/{battleId} + JWT"| Encounter

    Auth -->|"32 POST /internal/players over HTTPS"| Player
    Player -->|"33 PUT /internal/accounts/{accountId}/collection over HTTPS"| Monster
    Encounter -->|"34 POST /internal/accounts/{accountId}/battle-monsters over HTTPS"| Monster
    Encounter -->|"35 POST /internal/battles over HTTPS"| Simulator
    Encounter -->|"34a POST /internal/accounts/{accountId}/monsters/experience over HTTPS"| Monster
    Player -->|"35a GET /internal/accounts/{accountId}/summary over HTTPS"| Monster
    Player -->|"35b GET /internal/accounts/{accountId}/progress-summary over HTTPS"| Encounter

    Auth -->|"36 JDBC + DB credentials"| AuthDB
    Player -->|"37 JDBC + DB credentials"| PlayerDB
    Monster -->|"38 JDBC + DB credentials"| MonsterDB
    Encounter -->|"39 JDBC + DB credentials"| EncounterDB

```

**Legend:**

- Solid arrow: implemented and active in frontend HTTP mode.
- Orange dashed arrow: reserved for an operation where the frontend still uses mock or in-memory behavior (currently none).
- Authentication operations are public.
- Public game API operations require a JWT.
- Internal service calls bypass the Gateway and use the private TLS network.

The authentication endpoints are public. The Monster and Encounter API calls
carry a JWT. Internal calls do not pass through the Gateway and rely on the
private service network and configured TLS trust.

## Detailed Data Flow Review

| # | Source | Destination | Transport | Endpoint | Purpose |
|---|---|---|---|---|---|
| 1 | User | Frontend | HTTPS | — | Load and use UI |
| 2 | Frontend | Gateway Service | HTTPS | `POST /api/auth/login` | Submit user login credentials |
| 3 | Gateway Service | Auth Service | HTTPS/TLS | `POST /api/auth/login` | Authenticate user (with rate limiting), issue JWT and set `HttpOnly` refresh cookie |
| 4 | Frontend | Gateway Service | HTTPS | `POST /api/auth/registrations` | Submit new user registration |
| 5 | Gateway Service | Auth Service | HTTPS/TLS | `POST /api/auth/registrations` | Create pending user account |
| 6 | Frontend | Gateway Service | HTTPS | `POST /api/auth/registrations/{registrationId}/confirmation` | Submit registration confirmation |
| 7 | Gateway Service | Auth Service | HTTPS/TLS | `POST /api/auth/registrations/{registrationId}/confirmation` | Confirm and activate user account |
| 7a | Frontend | Gateway Service | HTTPS + HttpOnly cookie | `POST /api/auth/refresh` | Renew expired/missing in-memory JWT on startup or `401` |
| 7b | Gateway Service | Auth Service | HTTPS/TLS + HttpOnly cookie | `POST /api/auth/refresh` | Validate & rotate refresh token (revoke all on replay) and issue new JWT |
| 7c | Frontend | Gateway Service | HTTPS + HttpOnly cookie | `POST /api/auth/logout` | Terminate persistent user session |
| 7d | Gateway Service | Auth Service | HTTPS/TLS + HttpOnly cookie | `POST /api/auth/logout` | Revoke refresh token in DB and clear refresh cookie (`204`) |
| 8 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters` | Request player's monster collection |
| 9 | Gateway Service | Monster Service | HTTPS/TLS + JWT | `GET /api/monsters` | Retrieve player's monster collection |
| 10 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters/species` | Request all monster species in the game |
| 11 | Gateway Service | Monster Service | HTTPS/TLS + JWT | `GET /api/monsters/species` | Retrieve monster species catalogue |
| 12 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters/team` | Request active monster team |
| 13 | Gateway Service | Monster Service | HTTPS/TLS + JWT | `GET /api/monsters/team` | Retrieve active monster team |
| 14 | Frontend | Gateway Service | HTTPS + JWT | `PUT /api/monsters/team` | Submit updated monster team |
| 15 | Gateway Service | Monster Service | HTTPS/TLS + JWT | `PUT /api/monsters/team` | Update active monster team |
| 16 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters` | Request available encounters |
| 17 | Gateway Service | Encounter Service | HTTPS/TLS + JWT | `GET /api/encounters` | Retrieve available encounters |
| 18 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters/{encounterId}` | Request specific encounter details |
| 19 | Gateway Service | Encounter Service | HTTPS/TLS + JWT | `GET /api/encounters/{encounterId}` | Retrieve specific encounter details |
| 20 | Frontend | Gateway Service | HTTPS + JWT | `POST /api/encounters/{encounterId}/battles` | Request battle execution in encounter |
| 21 | Gateway Service | Encounter Service | HTTPS/TLS + JWT | `POST /api/encounters/{encounterId}/battles` | Initiate and execute encounter battle |
| 22 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/players/me/progress` | Request player progress |
| 23 | Gateway Service | Player Service | HTTPS/TLS + JWT | `GET /api/players/me/progress` | Retrieve player progress |
| 24 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters/{monsterId}` | Request specific monster details |
| 25 | Gateway Service | Monster Service | HTTPS/TLS + JWT | `GET /api/monsters/{monsterId}` | Retrieve specific monster details |
| 26 | Frontend | Gateway Service | HTTPS + JWT | `POST /api/monsters/{monsterId}/stat-points` | Submit monster stat-point allocation |
| 27 | Gateway Service | Monster Service | HTTPS/TLS + JWT | `POST /api/monsters/{monsterId}/stat-points` | Allocate monster stat points |
| 28 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters/battles` | Request battle history list |
| 29 | Gateway Service | Encounter Service | HTTPS/TLS + JWT | `GET /api/encounters/battles` | Retrieve battle history list |
| 30 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters/battles/{battleId}` | Request specific battle details |
| 31 | Gateway Service | Encounter Service | HTTPS/TLS + JWT | `GET /api/encounters/battles/{battleId}` | Retrieve specific battle details |
| 32 | Auth Service | Player Service | HTTPS/TLS + Service JWT | `POST /internal/players` | Create player profile after registration |
| 33 | Player Service | Monster Service | HTTPS/TLS + Service JWT | `PUT /internal/accounts/{accountId}/collection` | Initialize starter monster collection |
| 34 | Encounter Service | Monster Service | HTTPS/TLS + Service JWT | `POST /internal/accounts/{accountId}/battle-monsters` | Load battle monsters for encounter |
| 34a | Encounter Service | Monster Service | HTTPS/TLS + Service JWT | `POST /internal/accounts/{accountId}/monsters/experience` | Grant post-battle experience to team monsters |
| 35 | Encounter Service | Simulator Service | HTTPS/TLS + Service JWT | `POST /internal/battles` | Execute battle simulation |
| 35a | Player Service | Monster Service | HTTPS/TLS + Service JWT | `GET /internal/accounts/{accountId}/summary` | Collection size, team size and pending stat points for the player progress |
| 35b | Player Service | Encounter Service | HTTPS/TLS + Service JWT | `GET /internal/accounts/{accountId}/progress-summary` | Cleared encounters, wins/losses and final-boss status for the player progress |
| 36 | Auth Service | Auth PostgreSQL | JDBC | — | Read/write accounts, credentials, and SHA-256 hashed refresh tokens |
| 37 | Player Service | Player PostgreSQL | JDBC | — | Read/write player profile data |
| 38 | Monster Service | Monster PostgreSQL | JDBC | — | Read/write monsters, species catalogue, and teams |
| 39 | Encounter Service | Encounter PostgreSQL | JDBC | — | Read/write encounter progress and battle history |

## Trust Boundaries

| ID | Trust Boundary |
|----|----------------|
| TB1 | Internet / User Device ↔ Frontend and Gateway |
| TB2 | Application Services ↔ Databases |
| TB3 | Service-to-service communication over authenticated TLS channels |
| TB4 | Source repository and CI/CD pipeline ↔ deployed runtime environment |
| TB5 | AI coding agents / external LLM services ↔ developer workstation, source repository, and local secrets |


## Assets

| ID | Asset |
|----|--------|
| A1 | User accounts |
| A2 | User credentials |
| A3 | JWT secret |
| A4 | JWT access tokens |
| A5 | Player profiles |
| A6 | Monster collections |
| A7 | Team configurations |
| A8 | Encounter progress |
| A9 | Battle history |
| A10 | PostgreSQL databases |
| A11 | TLS certificates and keystores |
| A12 | Trust stores |
| A13 | Registration confirmation codes |
| A14 | Environment-variable secrets |
| A15 | Service availability and uptime |
| A16 | Audit logs and security-relevant event records |
| A17 | Refresh tokens (`HttpOnly` cookie) and stored SHA-256 refresh-token hashes |
| A18 | Source code and local configuration exposed to AI coding agent context |

## Attack Surfaces

| ID | Attack Surface |
|----|----------------|
| S1 | Frontend exposed to browsers |
| S2 | Gateway HTTPS endpoints |
| S3 | Registration endpoints |
| S4 | Login endpoints |
| S5 | JWT validation |
| S6 | Player Service APIs |
| S7 | Monster Service APIs |
| S8 | Encounter Service APIs |
| S9 | Internal service-to-service APIs |
| S10 | Simulator internal endpoint |
| S11 | PostgreSQL instances |
| S12 | TLS certificate handling |
| S13 | Docker secrets and mounted credentials |
| S14 | GitHub repository and source control |
| S15 | GitHub Actions CI/CD workflows |
| S16 | Third-party Maven and npm dependencies |
| S17 | Container images and Docker build artifacts |
| S18 | Cookie-authenticated session endpoints |
| S19 | In-memory login rate-limiter bucket map |
| S20 | AI-assisted coding workflow |

## STRIDE Threat Analysis

### STRIDE Walk-the-Diagram Matrix (Objects, Endpoints & Trust Boundaries)

Legend: `T#` = threat recorded in the register below · `✓` = STRIDE letter applies to this element type (covered by listed threats / no separate threat) · `—` = letter does not apply to this DFD element type.

#### 1. Objects (External Entities, Services, and Data Stores)

| Object / Service | DFD Type | S | T | R | I | D | E |
|---|---|---|---|---|---|---|---|
| **Player Browser (`User`)** | External Entity | T1, T3 | — | T9, T10 | — | — | — |
| **AI Coding Agents** | External Entity | ✓ | — | ✓ | T14 | — | — |
| **Frontend (React / Nginx)** | Process | ✓ | T5, T19 | ✓ | T19 | T15 | ✓ |
| **Gateway Service** | Process | T2 | T5 | T9 | T11 | T15 | T18 |
| **Auth Service** | Process | T1, T2, T3 | T6 | T10 | T11, T12 | T15, T16 | T18 |
| **Player Service** | Process | T4 | T6 | T9 | T11 | T16 | T17 |
| **Monster Service** | Process | T4 | T6 | T9 | T11 | T16 | T17 |
| **Encounter Service** | Process | T4 | T6 | T9 | T11 | T15 | T17 |
| **Simulator Service** | Process | T4 | T6 | ✓ | T11 | T20 | T4 |
| **Auth PostgreSQL (`AuthDB`)** | Data Store | — | T7, T21 | T10 | T13 | T15 | — |
| **Player PostgreSQL (`PlayerDB`)** | Data Store | — | T7, T21 | T9 | T13 | T16 | — |
| **Monster PostgreSQL (`MonsterDB`)** | Data Store | — | T7, T21 | T9 | T13 | T16 | — |
| **Encounter PostgreSQL (`EncounterDB`)** | Data Store | — | T7, T21 | T9 | T13 | T15 | — |
| **Secrets & TLS Keystores** | Data Store | — | T2, T8 | ✓ | T14 | ✓ | — |

#### 2. Endpoints & Data Flows (Arrows 1–39)

| Flow(s) | Endpoint / Channel | S | T | R | I | D | E |
|---|---|---|---|---|---|---|---|
| **Arrow 1** | Browser ↔ Frontend (`HTTPS` / Docker HTTP `3000:80`) | — | T5, T19 | — | T5, T19 | T15 | — |
| **Arrows 2–3** | `POST /api/auth/login` | T1 | T5 | T10 | T11 | T15 | — |
| **Arrows 4–7** | `POST /api/auth/registrations` & `/confirmation` | ✓ | T6 | T10 | T12 | T15 | — |
| **Arrows 7a–7d** | `POST /api/auth/refresh` & `/logout` (`HttpOnly` cookie) | T3 | T19 | T10 | T11 | T15 | T18 |
| **Arrows 8–15, 24–27** | Monster APIs (`/api/monsters/**`, `/team`, `/stat-points`) | T2 | T6 | T9 | T11 | T15 | T17, T18 |
| **Arrows 16–21, 28–31** | Encounter & Battle APIs (`/api/encounters/**`, `/battles`) | T2 | T6 | T9 | T11 | T15 | T17, T18 |
| **Arrows 22–23** | Player Progress API (`GET /api/players/me/progress`) | T2 | T5 | T9 | T11 | T15 | T17, T18 |
| **Arrows 32–35b** | Internal Service APIs (`/internal/**` + Service JWT) | T4 | T4 | ✓ | T11 | T16, T20 | T4 |
| **Arrows 36–39** | Service ↔ PostgreSQL (`JDBC`) | — | T7, T21 | — | T7, T13 | T15 | — |

#### 3. Trust Boundaries (`TB1`–`TB5`)

| Boundary | Crossing | Primary Threats |
|---|---|---|
| **TB1** | Internet / User Device ↔ Frontend & Gateway | T1, T2, T3, T5, T9, T10, T15, T18, T19 |
| **TB2** | Application Services ↔ PostgreSQL Databases | T7, T13, T21 |
| **TB3** | Service-to-Service Internal TLS Network | T4, T16, T20 |
| **TB4** | GitHub Repo & CI/CD Pipeline ↔ Runtime Containers | T8 |
| **TB5** | Developer Workstation & Secrets ↔ AI Coding Agents | T14 |

### Threat Register

| # | STRIDE | Where | Threat (Who does what to which asset) | Control | Test | Status |
|---|---|---|---|---|---|---|
| T1 | **S** (Spoofing) | Flow 2–3 (`POST /api/auth/login`, S4) | An attacker guesses a player's password to take over their account (`A1`, `A2`). | BCrypt password hashing (`SecurityConfig`), generic login failure responses, and per-email Bucket4j rate limiting (`LoginAttemptLimiter`). | `LoginServiceTest`, `LoginAttemptLimiterTest`, `AccountServiceTest` | **Partial** (rate limit is per-email only; distributed/multi-email credential stuffing is not rate-limited) |
| T2 | **S** (Spoofing) | Flow 2, 4–6 (Gateway / Resource Servers, S5) | An attacker forges a JWT access token to impersonate another player (`A3`, `A4`). | HS256 JWT signature & expiration validation (`JwtSecurityAutoConfiguration`, `JwtDecoderFactory`) using a per-installation 48-byte random Docker secret (`jwt_secret`, `infrastructure/runtime/jwt-secret.txt`), with the shared fallback secret removed (`#182`). | `JwtDecoderFactoryTest`, `JwtSecurityAutoConfigurationTest`, `infrastructure-ci.yml` | **Covered** |
| T3 | **S** (Spoofing) | Flow 7a–7d (`POST /api/auth/refresh`, S18) | An attacker replays a stolen refresh token cookie to mint new access tokens (`A4`, `A17`). | Refresh tokens are `HttpOnly` + `SameSite=Strict`, stored as SHA-256 hashes, rotated on every use, and replay revokes the token family (`RefreshTokenService`). | `RefreshTokenServiceTest`, `RefreshSessionIntegrationTest` | **Covered** |
| T4 | **S** (Spoofing) | Flow 32–35b (`/internal/**`, S9, S10) | A rogue caller or regular player invokes internal service endpoints (`POST /internal/players`, `/internal/battles`) to bypass game rules (`A5`, `A6`, `A8`). | Internal routes require a service JWT carrying `SCOPE_internal` (`JwtSecurityAutoConfiguration`, `ServiceTokenIssuer`, `ServiceTokenInterceptor`); services are not published on host ports. | `JwtSecurityAutoConfigurationTest`, `ServiceTokenIssuerTest`, `ServiceTokenInterceptorTest` | **Covered** |
| T5 | **T** (Tampering) | Flow 1–2 (Browser ↔ Frontend ↔ Gateway, TB1, S1, S2) | A network attacker intercepts or modifies credentials, tokens, or API payloads in transit (`A2`, `A4`). | Gateway serves HTTPS/TLS (`compose.yaml`); however Frontend container publishes plain HTTP on host port `3000:80`. | `infrastructure-ci.yml` (TLS store validation & HTTPS gateway checks) | **Partial** (Gateway TLS is verified in CI, but Frontend container port `3000:80` is HTTP and no negative untrusted-cert test exists) |
| T6 | **T** (Tampering) | Flow 12–15, 20–21, 26–27 (Monster & Encounter APIs, S7, S8) | A player sends malformed JSON, negative stat points, invalid team compositions, or forged battle outcomes (`A6`, `A7`, `A8`). | Strict Bean Validation DTOs, server-side battle orchestration (Simulator invoked by Encounter, never client), and server-side stat/team validation. | `TeamRequestValidationTest`, `TeamServiceTest`, `MonsterControllerTest`, `BattleControllerTest`, `BattleOrchestrationServiceTest` | **Covered** |
| T7 | **T** (Tampering) | Flow 36–39 (Services ↔ PostgreSQL, TB2, S11) | A compromised container on the Docker network eavesdrops on or alters JDBC traffic between a service and its PostgreSQL database (`A1`, `A10`). | None (JDBC URLs in `compose.yaml` do not require TLS / `sslmode=require`, and DB passwords fall back to development defaults). | None | **GAP** |
| T8 | **T** (Tampering) | TB4 (GitHub repo, Maven/npm dependencies, Docker images, S14–S17) | A vulnerable third-party dependency or compromised base image introduces exploitable code into production (`A15`, `A18`). | Non-root container execution verified in `infrastructure-ci.yml`; no automated SAST, dependency audit, or container image scanner in CI yet. | `infrastructure-ci.yml` (non-root mount check only; no vulnerability scan) | **GAP** |
| T9 | **R** (Repudiation) | Gateway Service (TB1 → TB2, S2) | A player or attacker performs unauthorized or destructive API requests (or probes endpoints) and denies it; no structured evidence exists (`A16`). | `GatewayAuditFilter` + `SecurityAuditLogger` emit one ASCII-safe JSON line per non-health request (`ts`, `event`, `user`, `resource`, `outcome`, `correlationId`, `method`, `status`), propagate `X-Correlation-Id`, redact `sub` on `401`, and never log raw JWTs (`#149`). | `SecurityAuditLoggerTest`, `GatewayAuditFilterIntegrationTest` | **GAP → Covered** |
| T10 | **R** (Repudiation) | Auth Service (`POST /api/auth/login`, `/registrations`, `/refresh`, `/logout`, S3, S4, S18) | Someone registers, logs in, fails repeated logins, or revokes a session and denies it; operators cannot trace authentication events (`A1`, `A16`). | `LoginController`, `RefreshController`, `LogoutController`, and `RegistrationController` emit structured JSON audit events via `SecurityAuditLogger` with `X-Correlation-Id` and never log passwords, JWTs, cookies, or confirmation codes (`#149`). | `SecurityAuditLoggerTest`, `AuthAuditLoggingIntegrationTest` | **GAP → Covered** |
| T11 | **I** (Information Disclosure) | All Backend Services (S2, S6–S8) | Internal stack traces, SQL errors, or class names leak to clients on malformed or unauthorized requests (`A10`, `A18`). | Centralized `GlobalExceptionHandler` & `SecurityErrorHandler` return sanitized RFC 7807 `ProblemDetail` JSON without stack traces. | `ErrorHandlingAutoConfigurationTest`, `ErrorResponseTest` | **Covered** |
| T12 | **I** (Information Disclosure) | Auth Service (`POST /api/auth/registrations`, S3, A13) | Registration confirmation codes are written to `auth-service` application logs in dev/CI mode (`gameplay-smoke.sh` reads them from logs), exposing codes to anyone with log access (`A13`). | SMTP mail sender supported for production (`SmtpEmailSender`), but fallback log mail mode prints codes to stdout. | `MailConfigurationTest`, `SmtpEmailSenderTest` | **Partial** (SMTP path tested; log-fallback mode must stay disabled in production) |
| T13 | **I** (Information Disclosure) | PostgreSQL Data Stores (TB2, S11, A1, A10) | Someone gaining access to database volumes or backups reads stored account/gameplay data (`A1`, `A5`–`A10`). | Passwords are BCrypt-hashed and refresh tokens are SHA-256 hashed; other columns (e.g. email, game data) are stored unencrypted at rest. | `AccountServiceTest`, `RefreshTokenServiceTest` | **Partial** (credentials/tokens hashed; full DB encryption at rest not enabled) |
| T14 | **I** (Information Disclosure) | Developer Workstation (TB5, S20, A14, A18) | A developer accidentally exposes `.env`, TLS private keys, or secrets to an AI coding agent or commits them to Git (`A3`, `A11`, `A14`). | `.gitignore` excludes `.env` and `infrastructure/runtime/tls/`; `infrastructure-ci.yml` verifies generated TLS material is git-ignored. | `infrastructure-ci.yml` ("Verify generated TLS material is ignored") | **Partial** (Git ignore is tested in CI; developer discipline required for AI agent context) |
| T15 | **D** (Denial of Service) | Gateway & Public Auth Endpoints (S2, S3, S19, A15) | An automated script floods `/api/auth/registrations`, `/api/monsters`, or `/api/encounters/{id}/battles`, exhausting CPU/DB connections or growing the in-memory login Bucket4j map (`A15`). | Per-email login rate limit (`LoginAttemptLimiter`) and confirmation attempt limit (`RegistrationService`); no gateway-wide rate limit or bounded bucket eviction. | `LoginAttemptLimiterTest`, `RegistrationServiceTest` | **Partial** (login & confirmation attempts limited; no global gateway rate limiting or map eviction) |
| T16 | **D** (Denial of Service) | Flow 32–33 (Auth → Player → Monster onboarding, S9, A15) | Transient downtime of Player or Monster Service leaves newly confirmed accounts stuck in a broken/half-initialized state (`A5`, `A6`, `A15`). | Transactional outbox pattern (`shared-outbox`) retries cross-service onboarding calls safely until accepted. | `OutboxRelayIntegrationTest`, `RegistrationServiceIntegrationTest` | **Covered** |
| T17 | **E** (Elevation of Privilege) | Flow 12–31 (Player, Monster, Encounter APIs, S6–S8) | An authenticated player accesses or modifies another player's profile, monsters, team, or battle history by guessing IDs (`A5`–`A9`). | Every service derives `accountId` from the verified JWT `sub` claim and enforces ownership checks on all queries/mutations. | `TeamServiceTest`, `MonsterControllerTest`, `EncounterControllerTest`, `PlayerSecurityIntegrationTest`, `infrastructure/tests/gameplay-smoke.sh` | **Covered** |
| T18 | **E** (Elevation of Privilege) | Flow 2, 4–6 (Stolen Access Token, S5, A4) | An attacker who steals a valid JWT access token continues acting as the victim after logout (`A4`, `A6`–`A9`). | Short-lived stateless JWT access tokens + refresh token revocation on logout; no server-side access-token denylist. | `AccessTokenIssuerTest`, `RefreshSessionIntegrationTest` | **Partial** (token expiration & logout refresh revocation are tested; stolen access token remains valid until `exp`) |
| T19 | **T / I** (Tampering / Info Disclosure) | Flow 1, 7a–7d (Frontend Browser & Session Cookies, TB1, S1, S18) | A malicious site triggers cross-site requests (CSRF) or injected script (XSS) to steal session cookies or act as a logged-in player (`A4`, `A17`). | Refresh cookie is `HttpOnly` + `SameSite=Strict` behind same-origin Nginx/Vite `/api` proxy; React escapes rendered text by default; strict Gateway CORS allowlist (`application.yml`). | `RefreshSessionIntegrationTest` (cookie flags), Frontend Vitest session tests | **Partial** (cookie flags and session flow are tested; no Content-Security-Policy header configured on Nginx yet) |
| T20 | **D** (Denial of Service) | Flow 35 (`POST /internal/battles`, Simulator Service, S10, A15) | A degenerate monster matchup causes an infinite battle loop, hanging Simulator and Encounter threads (`A15`). | Deterministic simulation capped at `MAX_ROUNDS = 10` (`BattleService`) with unique-team validation and `SCOPE_internal` access control. | `BattleServiceTest`, `BattleControllerTest` | **Covered** |
| T21 | **T / I** (Tampering / Info Disclosure) | Flow 36–39 (Services ↔ PostgreSQL, TB2, S11, A10) | Crafted user input injects SQL into persistence queries to read or modify arbitrary database rows (`A1`, `A5`–`A10`). | All services use Spring Data JPA parameterized queries and Flyway-managed schemas; no dynamic string-concatenated SQL. | `MonsterRepositoryTest`, `PlayerRepositoryTest`, `EncounterPersistenceTest`, `RegistrationServiceIntegrationTest` | **Covered** |

## Risk Rating & Decisions (GAP and Partial Rows)

Covered rows (`T2`, `T3`, `T4`, `T6`, `T9`, `T10`, `T11`, `T16`, `T17`, `T20`, `T21`) require no further action as long as their tests remain green in CI. Every `GAP` and `Partial` row (plus newly closed `T9`, `T10`, and `T2`) is rated below on its **residual risk after existing controls**:

| Threat | Status | Likelihood | Impact | One-Line Reason | Decision |
|---|---|---|---|---|---|
| **T9, T10** (No security audit logs in Gateway & Auth) | **GAP → Covered** | **High → Low** | **High → Low** | Closed by `#149`: structured JSON audit logging in Gateway and Auth with `X-Correlation-Id` propagation, secret exclusion, and log-injection tests. | **Mitigated (`#149`):** Verified by `SecurityAuditLoggerTest`, `GatewayAuditFilterIntegrationTest`, and `AuthAuditLoggingIntegrationTest`. |
| **T2** (Shared default `JWT_SECRET` fallback) | **Partial → Covered** | **High → Low** | **High → Low** | Closed by `#182`: each installation generates its own 48-byte random `jwt_secret` Docker secret and the shared fallback was removed. | **Mitigated (`#182`):** Verified by `JwtDecoderFactoryTest`, `JwtSecurityAutoConfigurationTest`, and `infrastructure-ci.yml`. |
| **T8** (No automated SAST / dependency / image scanning in CI) | **GAP** | **Medium** | **High** | Known CVEs in Maven/npm libraries or base images could ship unnoticed without automated CI scans. | **Mitigate next (`#144`):** Add dependency and container vulnerability scanning to GitHub Actions CI. |
| **T15** (No global gateway rate limit; unbounded login bucket map) | **Partial** | **High** | **Medium** | Anyone with a script can flood registration or gameplay endpoints today, degrading availability; no data is lost. | **Accept for V1 / Mitigate later:** Revisit after audit logs (`#149`) and Locust load tests (`#129`) establish baseline traffic thresholds to tune gateway rate limits and bounded bucket eviction. |
| **T5** (Frontend served over HTTP `3000:80`; no untrusted-cert test) | **Partial** | **Medium** | **High** | Gateway enforces HTTPS, but plain HTTP on the frontend port exposes initial page loads on untrusted networks. | **Mitigate / Transfer before production:** Keep local Docker dev on `3000:80`, terminate TLS at a reverse proxy/ingress in production, and add a negative untrusted-certificate check when hardening `infrastructure-ci.yml`. |
| **T1** (Credential stuffing across multiple emails) | **Partial** | **Medium** | **Medium** | Per-email rate limiting and BCrypt stop single-account brute force, but distributed guessing across many accounts still affects individual users. | **Accept for V1:** Revisit if audit logs (`#149`) show multi-account denied-login spikes; add IP/gateway throttling then. |
| **T12** (Confirmation codes logged in dev/CI fallback mail mode) | **Partial** | **Medium** | **Medium** | Only affects environments where SMTP is unconfigured and an attacker already has container log access. | **Avoid in production:** Require SMTP (`SmtpEmailSender`) in non-local deployments; keep log-mail strictly for local dev and CI smoke tests. |
| **T18** (Stolen access token usable until `exp`) | **Partial** | **Medium** | **Medium** | Requires stealing a short-lived token first; blast radius is one account until expiration, and refresh tokens are revoked on logout. | **Accept:** Short access-token TTL keeps exposure small without adding stateful token lookups on every request; revisit if compliance requires instant revocation. |
| **T7** (Unencrypted JDBC + default dev DB passwords) | **GAP** | **Low** | **High** | Exploiting internal DB traffic requires a foothold already inside the isolated Docker network (`TB2`). | **Accept for local Docker Compose / Mitigate before production:** Enable PostgreSQL TLS (`sslmode=require`) and external secret injection before deploying outside a single-host Compose network. |
| **T13** (Non-credential DB columns unencrypted at rest) | **Partial** | **Low** | **High** | Passwords (BCrypt) and refresh tokens (SHA-256) are hashed; reading other columns requires host/volume access. | **Transfer / Accept for V1:** Rely on encrypted host/cloud storage volumes in production; revisit if additional PII fields are added to the schema. |
| **T14** (Secrets exposed to AI agent context or Git) | **Partial** | **Low** | **High** | `.gitignore` and CI guardrails prevent committing TLS keys, but local `.env` exposure depends on developer workflow. | **Accept with process control:** Never paste `.env`, keystores, or production credentials into AI prompts; revisit if team adds pre-commit secret scanning (e.g., `gitleaks`). |
| **T19** (Frontend missing CSP header for defense-in-depth against XSS) | **Partial** | **Low** | **Medium** | React auto-escaping and `HttpOnly` + `SameSite=Strict` cookies already block most XSS/CSRF vectors; no user-generated HTML is rendered. | **Accept for V1:** Add a `Content-Security-Policy` header in Nginx before public internet deployment or if rich user text/HTML features are introduced. |

### Closed Gaps & Residual Risk

- **`T9`, `T10` (`#149` — Security Audit Logging):**
  - **Implemented:** `SecurityAuditLogger` (`shared-contracts`), `GatewayAuditFilter` (`gateway-service`), and auth-event logging in `auth-service` (`LoginController`, `RefreshController`, `LogoutController`, `RegistrationController`) with `X-Correlation-Id` propagation.
  - **Verification:** `SecurityAuditLoggerTest` (unit), `GatewayAuditFilterIntegrationTest` (integration), and `AuthAuditLoggingIntegrationTest` (integration). Removing any `SecurityAuditLogger.audit(...)` call causes the corresponding test to fail.
  - **Residual risk:** Audit lines are emitted to standard output via the `"audit"` logger so the application itself cannot edit past records; however, anyone with host or container-runtime access can still modify or discard local container logs. Before production deployment, ship container stdout logs to an external, append-only log collector (e.g. Loki, ELK, or cloud logging).
- **`T2` (`#182` — Per-Installation JWT Signing Secret):**
  - **Implemented:** Removed the shared `change-me-development-only-jwt-secret` fallback from `compose.yaml` and `.env.example`; each installation generates a random 48-byte `jwt_secret` Docker secret (`infrastructure/runtime/jwt-secret.txt`, git-ignored).
  - **Verification:** `JwtDecoderFactoryTest`, `JwtSecurityAutoConfigurationTest`, and `infrastructure-ci.yml`.
  - **Residual risk:** Anyone with host filesystem access to `infrastructure/runtime/jwt-secret.txt` can read the signing key; in production, inject and rotate `jwt_secret` via an external secret manager (e.g. Vault, AWS Secrets Manager, or Kubernetes Secrets).