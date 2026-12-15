# Threat Model – Monster Tamers

## Assumptions checked against the current system

- Frontend runs in a browser served by a standalone unprivileged Nginx container (`frontend/compose.yaml`, `USER nginx` on pinned `alpine:3.25.0`, outside the `backend` Docker network) over HTTPS/TLS (`3000:8080`) with strict security headers (`CSP` with `connect-src 'self' https://localhost:8080`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`) and calls `https://localhost:8080/api` directly over HTTPS with Gateway CORS (`allowCredentials: true`) while preserving `SameSite=Strict` cookies (schemeful same-site on `https://localhost`).
- Gateway Service is the single public backend entry point, enforcing HTTPS/TLS (one-way TLS for browsers, mTLS client authentication to internal services), structured audit logging (`GatewayAuditFilter`), configurable per-IP token-bucket rate limiting (`GatewayRateLimitFilter`), explicit HTTP client timeouts, and per-service Resilience4j circuit breakers (`GatewayResilienceConfig`, `GatewayFallbackController`).
- All internal service-to-service communication enforces **Mutual TLS (mTLS)** (`server.ssl.client-auth=need`, `extendedKeyUsage=serverAuth,clientAuth`, CA-signed per-service `server.p12` keystores and `truststore.p12`), paired with short-lived `SCOPE_internal` Service JWTs; `player-service` and `encounter-service` additionally wrap outbound internal calls with per-service Resilience4j circuit breakers (`ResilientClientInterceptor`), while `auth-service` → `player-service` uses explicit connect/read timeouts and transactional outbox retries (`shared-outbox`). All service-to-PostgreSQL connections use JDBC over TLS (`ssl=on`, `sslmode=verify-full&sslrootcert=/run/tls/ca.crt`).
- Auth Service owns registration, confirmation, login (with bounded per-email Bucket4j rate limiting), refresh-token rotation/replay protection, logout revocation, BCrypt password hashing, SHA-256 refresh-token hashing, AES-256-GCM email encryption at rest, and a transactional onboarding outbox (`auth_outbox_message`).
- Each business service owns its own PostgreSQL database with an isolated per-DB random secret file mounted read-only under `/run/secrets/` and no hardcoded password fallbacks.

## Data Flow Diagram (DFD)

![Monster Tamers Threat Model — System Data Flows & Trust Boundaries (TB1–TB5)](threat-model-dfd.svg)

<details>
<summary>Mermaid source (aggregated flows)</summary>

```mermaid
flowchart LR
    User[Player Browser]

    subgraph ZoneClient["Untrusted Client Zone (TB1 edge)"]
        User
    end

    subgraph ZoneFrontend["Standalone Frontend Container (outside backend network)"]
        Frontend[Frontend]
    end

    subgraph ZoneBackend["Private backend Network (TB3: mTLS + Service JWTs)"]
        Gateway[Gateway Service]
        Auth[Auth Service]
        Player[Player Service]
        Monster[Monster Service]
        Encounter[Encounter Service]
        Simulator[Simulator Service]
    end

    subgraph ZoneData["Isolated PostgreSQL Containers (TB2: JDBC + TLS verify-full)"]
        AuthDB[(Auth PostgreSQL)]
        PlayerDB[(Player PostgreSQL)]
        MonsterDB[(Monster PostgreSQL)]
        EncounterDB[(Encounter PostgreSQL)]
    end

    User -->|"1 HTTPS (TB1)"| Frontend
    Frontend -->|"2 HTTPS + JWT (TB1)"| Gateway

    Gateway -->|"3 mTLS"| Auth
    Gateway -->|"4 mTLS + JWT"| Player
    Gateway -->|"5 mTLS + JWT"| Monster
    Gateway -->|"6 mTLS + JWT"| Encounter

    Auth -->|"7 mTLS + Service JWT"| Player
    Player -->|"8 mTLS + Service JWT"| Monster
    Player -->|"8a mTLS + Service JWT"| Encounter
    Encounter -->|"9 mTLS + Service JWT"| Monster
    Encounter -->|"10 mTLS + Service JWT"| Simulator

    Auth -->|"11 JDBC over TLS (TB2)"| AuthDB
    Player -->|"12 JDBC over TLS (TB2)"| PlayerDB
    Monster -->|"13 JDBC over TLS (TB2)"| MonsterDB
    Encounter -->|"14 JDBC over TLS (TB2)"| EncounterDB
```

</details>

## Data Flow Review

| # | Source | Destination | Transport | Purpose |
|---|---|---|---|---|
| 1 | User | Frontend | HTTPS | Load UI |
| 2 | Frontend | Gateway | HTTPS + JWT | API requests |
| 3 | Gateway | Auth Service | mTLS (HTTPS) | Login, registration, confirmation, refresh, logout |
| 4 | Gateway | Player Service | mTLS + JWT | Player profile and progress |
| 5 | Gateway | Monster Service | mTLS + JWT | Collection, species catalogue, and teams |
| 6 | Gateway | Encounter Service | mTLS + JWT | Encounters and battles |
| 7 | Auth Service | Player Service | mTLS + Service JWT | Create player after registration |
| 8 | Player Service | Monster Service | mTLS + Service JWT | Initialize collection and read the collection summary |
| 8a | Player Service | Encounter Service | mTLS + Service JWT | Read the encounter progress summary |
| 9 | Encounter Service | Monster Service | mTLS + Service JWT | Load battle monsters, grant battle experience, and award monster drops |
| 10 | Encounter Service | Simulator Service | mTLS + Service JWT | Execute battle simulation |
| 11 | Auth Service | Auth PostgreSQL | JDBC + TLS | Accounts and credentials |
| 12 | Player Service | Player PostgreSQL | JDBC + TLS | Player profile data |
| 13 | Monster Service | Monster PostgreSQL | JDBC + TLS | Monsters and teams |
| 14 | Encounter Service | Encounter PostgreSQL | JDBC + TLS | Encounter progress and battle history |

## Detailed Data Flow Diagram: Individual API Calls

This version expands the aggregated flows above. Each implemented HTTP
operation is represented by its own arrow. Every frontend operation is backed by
the real services (none remain mock-backed in the frontend); `GET /api/players/me`
(arrows `22a`/`23a`) is implemented on the backend and verified by API tests,
while the React UI currently uses `GET /api/players/me/progress`.

```mermaid
flowchart LR
    User[Player Browser]

    subgraph ZoneClient["Untrusted Client Zone (TB1 edge)"]
        User
    end

    subgraph ZoneFrontend["Standalone Frontend Container (outside backend network)"]
        Frontend[Frontend]
    end

    subgraph ZoneBackend["Private backend Network (TB3: mTLS + Service JWTs)"]
        Gateway[Gateway Service]
        Auth[Auth Service]
        Player[Player Service]
        Monster[Monster Service]
        Encounter[Encounter Service]
        Simulator[Simulator Service]
    end

    subgraph ZoneData["Isolated PostgreSQL Containers (TB2: JDBC + TLS verify-full)"]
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

    Frontend -->|"10a GET /api/monsters/species/{speciesId} + JWT"| Gateway
    Gateway -->|"11a GET /api/monsters/species/{speciesId} + JWT"| Monster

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

    User -->|"22a GET /api/players/me + JWT (public API)"| Gateway
    Gateway -->|"23a GET /api/players/me + JWT"| Player

    Frontend -->|"24 GET /api/monsters/{monsterId} + JWT"| Gateway
    Gateway -->|"25 GET /api/monsters/{monsterId} + JWT"| Monster

    Frontend -->|"26 POST /api/monsters/{monsterId}/stat-points + JWT"| Gateway
    Gateway -->|"27 POST /api/monsters/{monsterId}/stat-points + JWT"| Monster

    Frontend -->|"28 GET /api/encounters/battles + JWT"| Gateway
    Gateway -->|"29 GET /api/encounters/battles + JWT"| Encounter

    Frontend -->|"30 GET /api/encounters/battles/{battleId} + JWT"| Gateway
    Gateway -->|"31 GET /api/encounters/battles/{battleId} + JWT"| Encounter

    Auth -->|"32 POST /internal/players over mTLS"| Player
    Player -->|"33 PUT /internal/accounts/{accountId}/collection over mTLS"| Monster
    Encounter -->|"34 POST /internal/accounts/{accountId}/battle-monsters over mTLS"| Monster
    Encounter -->|"35 POST /internal/battles over mTLS"| Simulator
    Encounter -->|"34a POST /internal/accounts/{accountId}/monsters/experience over mTLS"| Monster
    Encounter -->|"34b POST /internal/accounts/{accountId}/collection/monsters over mTLS"| Monster
    Player -->|"35a GET /internal/accounts/{accountId}/summary over mTLS"| Monster
    Player -->|"35b GET /internal/accounts/{accountId}/progress-summary over mTLS"| Encounter

    Auth -->|"36 JDBC over TLS"| AuthDB
    Player -->|"37 JDBC over TLS"| PlayerDB
    Monster -->|"38 JDBC over TLS"| MonsterDB
    Encounter -->|"39 JDBC over TLS"| EncounterDB

```

**Legend:**

- Solid arrow: implemented HTTP operation (all frontend operations run against the real backend in HTTP mode; `22a`/`23a` `GET /api/players/me` is an implemented public API verified by tests and not currently called by the React UI).
- Orange dashed arrow: reserved for an operation where the frontend still uses mock or in-memory behavior (currently none).
- Authentication operations are public.
- Public game API operations require a JWT.
- Internal service calls bypass the Gateway and use the private `backend` mTLS network (`server.ssl.client-auth=need`) with 60s `SCOPE_internal` Service JWTs.

The authentication endpoints are public. The Player, Monster, and Encounter API calls
carry a JWT. Internal calls do not pass through the Gateway and require both
mutual TLS client authentication and a short-lived `SCOPE_internal` Service JWT.

## Detailed Data Flow Review

| # | Source | Destination | Transport | Endpoint | Purpose |
|---|---|---|---|---|---|
| 1 | User | Frontend | HTTPS | — | Load and use UI |
| 2 | Frontend | Gateway Service | HTTPS | `POST /api/auth/login` | Submit user login credentials |
| 3 | Gateway Service | Auth Service | mTLS | `POST /api/auth/login` | Authenticate user (with rate limiting), issue JWT and set `HttpOnly` refresh cookie |
| 4 | Frontend | Gateway Service | HTTPS | `POST /api/auth/registrations` | Submit new user registration |
| 5 | Gateway Service | Auth Service | mTLS | `POST /api/auth/registrations` | Create pending user account |
| 6 | Frontend | Gateway Service | HTTPS | `POST /api/auth/registrations/{registrationId}/confirmation` | Submit registration confirmation |
| 7 | Gateway Service | Auth Service | mTLS | `POST /api/auth/registrations/{registrationId}/confirmation` | Confirm and activate user account |
| 7a | Frontend | Gateway Service | HTTPS + HttpOnly cookie | `POST /api/auth/refresh` | Renew expired/missing in-memory JWT on startup or `401` |
| 7b | Gateway Service | Auth Service | mTLS + HttpOnly cookie | `POST /api/auth/refresh` | Validate & rotate refresh token (revoke all on replay) and issue new JWT |
| 7c | Frontend | Gateway Service | HTTPS + HttpOnly cookie | `POST /api/auth/logout` | Terminate persistent user session |
| 7d | Gateway Service | Auth Service | mTLS + HttpOnly cookie | `POST /api/auth/logout` | Revoke refresh token in DB and clear refresh cookie (`204`) |
| 8 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters` | Request player's monster collection |
| 9 | Gateway Service | Monster Service | mTLS + JWT | `GET /api/monsters` | Retrieve player's monster collection |
| 10 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters/species` | Request all monster species in the game |
| 11 | Gateway Service | Monster Service | mTLS + JWT | `GET /api/monsters/species` | Retrieve monster species catalogue |
| 10a | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters/species/{speciesId}` | Request one monster species by ID |
| 11a | Gateway Service | Monster Service | mTLS + JWT | `GET /api/monsters/species/{speciesId}` | Retrieve single monster species details |
| 12 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters/team` | Request active monster team |
| 13 | Gateway Service | Monster Service | mTLS + JWT | `GET /api/monsters/team` | Retrieve active monster team |
| 14 | Frontend | Gateway Service | HTTPS + JWT | `PUT /api/monsters/team` | Submit updated monster team |
| 15 | Gateway Service | Monster Service | mTLS + JWT | `PUT /api/monsters/team` | Update active monster team |
| 16 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters` | Request available encounters |
| 17 | Gateway Service | Encounter Service | mTLS + JWT | `GET /api/encounters` | Retrieve available encounters |
| 18 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters/{encounterId}` | Request specific encounter details |
| 19 | Gateway Service | Encounter Service | mTLS + JWT | `GET /api/encounters/{encounterId}` | Retrieve specific encounter details |
| 20 | Frontend | Gateway Service | HTTPS + JWT | `POST /api/encounters/{encounterId}/battles` | Request battle execution in encounter |
| 21 | Gateway Service | Encounter Service | mTLS + JWT | `POST /api/encounters/{encounterId}/battles` | Initiate and execute encounter battle |
| 22 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/players/me/progress` | Request player progress |
| 23 | Gateway Service | Player Service | mTLS + JWT | `GET /api/players/me/progress` | Retrieve player progress |
| 22a | Public API Client | Gateway Service | HTTPS + JWT | `GET /api/players/me` | Request authenticated player profile (implemented public API; not currently called by React UI) |
| 23a | Gateway Service | Player Service | mTLS + JWT | `GET /api/players/me` | Retrieve (or initialize) authenticated player profile |
| 24 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/monsters/{monsterId}` | Request specific monster details |
| 25 | Gateway Service | Monster Service | mTLS + JWT | `GET /api/monsters/{monsterId}` | Retrieve specific monster details |
| 26 | Frontend | Gateway Service | HTTPS + JWT | `POST /api/monsters/{monsterId}/stat-points` | Submit monster stat-point allocation |
| 27 | Gateway Service | Monster Service | mTLS + JWT | `POST /api/monsters/{monsterId}/stat-points` | Allocate monster stat points |
| 28 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters/battles` | Request battle history list |
| 29 | Gateway Service | Encounter Service | mTLS + JWT | `GET /api/encounters/battles` | Retrieve battle history list |
| 30 | Frontend | Gateway Service | HTTPS + JWT | `GET /api/encounters/battles/{battleId}` | Request specific battle details |
| 31 | Gateway Service | Encounter Service | mTLS + JWT | `GET /api/encounters/battles/{battleId}` | Retrieve specific battle details |
| 32 | Auth Service | Player Service | mTLS + Service JWT | `POST /internal/players` | Create player profile after registration |
| 33 | Player Service | Monster Service | mTLS + Service JWT | `PUT /internal/accounts/{accountId}/collection` | Initialize starter monster collection |
| 34 | Encounter Service | Monster Service | mTLS + Service JWT | `POST /internal/accounts/{accountId}/battle-monsters` | Load battle monsters for encounter |
| 34a | Encounter Service | Monster Service | mTLS + Service JWT | `POST /internal/accounts/{accountId}/monsters/experience` | Grant post-battle experience to team monsters |
| 34b | Encounter Service | Monster Service | mTLS + Service JWT | `POST /internal/accounts/{accountId}/collection/monsters` | Award egg or boss-drop reward monster to player collection |
| 35 | Encounter Service | Simulator Service | mTLS + Service JWT | `POST /internal/battles` | Execute battle simulation |
| 35a | Player Service | Monster Service | mTLS + Service JWT | `GET /internal/accounts/{accountId}/summary` | Collection size, team size and pending stat points for the player progress |
| 35b | Player Service | Encounter Service | mTLS + Service JWT | `GET /internal/accounts/{accountId}/progress-summary` | Cleared encounters, wins/losses and final-boss status for the player progress |
| 36 | Auth Service | Auth PostgreSQL | JDBC + TLS | — | Read/write accounts, credentials, SHA-256 hashed refresh tokens, and auth outbox messages |
| 37 | Player Service | Player PostgreSQL | JDBC + TLS | — | Read/write player profile data |
| 38 | Monster Service | Monster PostgreSQL | JDBC + TLS | — | Read/write monsters, species catalogue, and teams |
| 39 | Encounter Service | Encounter PostgreSQL | JDBC + TLS | — | Read/write encounter progress and battle history |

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
| S13 | Mounted secret files and credentials |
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
| **Arrow 1** | Browser ↔ Frontend (`HTTPS` `3000:8080`) | — | T5, T19 | — | T5, T19 | T15 | — |
| **Arrows 2–3** | `POST /api/auth/login` | T1 | T5 | T10 | T11 | T15 | — |
| **Arrows 4–7** | `POST /api/auth/registrations` & `/confirmation` | ✓ | T6 | T10 | T12 | T15 | — |
| **Arrows 7a–7d** | `POST /api/auth/refresh` & `/logout` (`HttpOnly` cookie) | T3 | T19 | T10 | T11 | T15 | T18 |
| **Arrows 8–15, 10a–11a, 24–27** | Monster APIs (`/api/monsters/**`, `/team`, `/stat-points`) | T2 | T6 | T9 | T11 | T15 | T17, T18 |
| **Arrows 16–21, 28–31** | Encounter & Battle APIs (`/api/encounters/**`, `/battles`) | T2 | T6 | T9 | T11 | T15 | T17, T18 |
| **Arrows 22–23a** | Player APIs (`GET /api/players/me`, `/me/progress`) | T2 | T5 | T9 | T11 | T15 | T17, T18 |
| **Arrows 32–35b** | Internal Service APIs (`/internal/**`, mTLS + Service JWT) | T4 | T4 | ✓ | T11 | T16, T20 | T4 |
| **Arrows 36–39** | Service ↔ PostgreSQL (`JDBC + TLS (verify-full)`) | — | T7, T21 | — | T7, T13 | T15 | — |

#### 3. Trust Boundaries (`TB1`–`TB5`)

| Boundary | Crossing | Primary Threats |
|---|---|---|
| **TB1** | Internet / User Device ↔ Frontend & Gateway | T1, T2, T3, T5, T9, T10, T15, T17, T18, T19 |
| **TB2** | Application Services ↔ PostgreSQL Databases | T7, T13, T21 |
| **TB3** | Service-to-Service Internal TLS Network | T4, T16, T20 |
| **TB4** | GitHub Repo & CI/CD Pipeline ↔ Runtime Containers | T8 |
| **TB5** | Developer Workstation & Secrets ↔ AI Coding Agents | T14 |

### Threat Register

| # | STRIDE | Where | Threat (Who does what to which asset) | Control | Test | Status |
|---|---|---|---|---|---|---|
| T1 | **S** (Spoofing) | Flow 2–3 (`POST /api/auth/login`, S4) | An attacker guesses a player's password or runs credential stuffing across multiple accounts (`A1`, `A2`). | BCrypt password hashing (`SecurityConfig`), generic login failure responses, bounded per-email Bucket4j throttling (`LoginAttemptLimiter`), and per-IP Gateway rate limiting (`GatewayRateLimitFilter`). | `LoginServiceTest`, `LoginAttemptLimiterTest`, `AccountServiceTest`, `GatewayRateLimitFilterIntegrationTest` | **Partial → Covered** |
| T2 | **S** (Spoofing) | Flow 2, 4–6 (Resource Servers via Gateway, S5) | An attacker forges a JWT access token to impersonate another player (`A3`, `A4`). | HS256 JWT signature & expiration validation (`JwtSecurityAutoConfiguration`, `JwtDecoderFactory`) using a per-installation 48-byte random mounted secret file (`jwt_secret`, `infrastructure/runtime/jwt-secret.txt`), with the shared fallback secret removed (`#182`). | `JwtDecoderFactoryTest`, `JwtSecurityAutoConfigurationTest`, `infrastructure-ci.yml` | **Covered** |
| T3 | **S** (Spoofing) | Flow 7a–7d (`POST /api/auth/refresh`, S18) | An attacker replays a stolen refresh token cookie to mint new access tokens (`A4`, `A17`). | Refresh tokens are `HttpOnly` + `Secure` + `SameSite=Strict`, stored as SHA-256 hashes, rotated on every use, and replay revokes the token family (`RefreshTokenService`). | `RefreshTokenServiceTest`, `RefreshSessionIntegrationTest` | **Covered** |
| T4 | **S** (Spoofing) | Flow 32–35b (`/internal/**`, S9, S10) | A rogue caller or regular player invokes internal service endpoints (`POST /internal/players`, `/internal/battles`) to bypass game rules (`A5`, `A6`, `A8`). | All internal services require mutual TLS client certificates (`server.ssl.client-auth=need`, CA-signed per-service keystores) plus a short-lived 60s HS256 Service JWT carrying `SCOPE_internal` (`JwtSecurityAutoConfiguration`, `ServiceTokenIssuer`, `ServiceTokenInterceptor`); default `compose.yaml` / `backend/compose.yaml` does not publish internal service host ports (ports `8081`–`8084` are only bound locally when explicitly applying the `backend/compose.component-tests.yaml` overlay, with mTLS still enforced). | `JwtSecurityAutoConfigurationTest`, `ServiceTokenIssuerTest`, `ServiceTokenInterceptorTest`, `infrastructure-ci.yml` ("Verify internal services enforce mTLS") | **Covered** |
| T5 | **T** (Tampering) | Flow 1–2 (Browser ↔ Frontend ↔ Gateway, TB1, S1, S2) | A network attacker intercepts or modifies credentials, tokens, or API payloads in transit (`A2`, `A4`). | Both Frontend (unprivileged `USER nginx` on pinned `alpine:3.25.0`, `3000:8080`, TLS 1.2/1.3) and Gateway (`8080`) enforce HTTPS/TLS using dedicated CA-signed certificates (`infrastructure/tls/init-runtime.sh`); plaintext HTTP is disabled on both ports. | `infrastructure-ci.yml` (TLS store validation, Frontend & Gateway HTTPS checks, plaintext HTTP rejection, and negative untrusted-certificate rejection) | **Partial → Covered** |
| T6 | **T** (Tampering) | Flow 2–7d, 12–15, 20–21, 26–27, 34a–35 (Auth, Monster, Encounter & Simulator APIs, S3, S4, S7–S10) | A player or rogue caller sends malformed JSON, oversized payloads/cookies, negative stat points, invalid monster classes, invalid team compositions, concurrent duplicate requests (double-spending stat points, duplicating starters/profiles, regressing progress), or forged battle/boss-drop outcomes (`A1`, `A5`, `A6`, `A7`, `A8`). | Strict Bean Validation DTOs with length/range/pattern bounds (`RegistrationRequest`, `LoginRequest`, `GrantExperienceRequest`, `BattleRequest`), Base64URL cookie syntax validation (`RefreshTokenCookieHelper`), server-side battle orchestration and `boss_only` species gating, PostgreSQL `CHECK` invariants (`V20261212_1200__*`), `PESSIMISTIC_WRITE` row locks (`ORDER BY id` XP grants, stat-point spending, team replacement), and atomic idempotency/monotonic upserts (`account_collection_init`, `insertIfAbsent`, `markCleared`/`unlockIfLocked`). | `AuthRequestValidationTest`, `RefreshTokenCookieHelperTest`, `TeamRequestValidationTest`, `TeamServiceTest`, `MonsterControllerTest`, `InternalExperienceControllerTest`, `BattleControllerTest`, `BattleOrchestrationServiceTest`, `MonsterIntegrityIntegrationTest`, `EncounterIntegrityIntegrationTest`, `PlayerConcurrencyIntegrationTest` | **Covered** |
| T7 | **T** (Tampering) | Flow 36–39 (Services ↔ PostgreSQL, TB2, S11) | A compromised container on the Docker network eavesdrops on or alters JDBC traffic between a service and its PostgreSQL database (`A1`, `A10`). | All 4 PostgreSQL containers run with `ssl=on` and dedicated CA-signed certificates; all 4 JDBC URLs enforce `sslmode=verify-full&sslrootcert=/run/tls/ca.crt`; DB passwords use per-DB random read-only mounted secret files (`*_db_password`) with no hardcoded fallbacks. | `infrastructure-ci.yml` ("Validate generated TLS stores", "Verify PostgreSQL TLS is enabled" checking `SHOW ssl;` = `on` and active `pg_stat_ssl` connections, `gameplay-smoke.sh`) | **GAP → Covered** |
| T8 | **T** (Tampering) | TB4 (GitHub repo, Maven/npm dependencies, Docker images, S14–S17) | A vulnerable third-party dependency or compromised base image introduces exploitable code into production (`A15`, `A18`). | Non-root container execution verified for backend & frontend; automated Trivy container image scanning (`--severity CRITICAL,HIGH --ignore-unfixed --exit-code 1`; see [trivy-results_final.txt](trivy/trivy-results_final.txt)) plus automated static & dependency analysis in CI (`infrastructure-ci.yml`, `backend-ci.yml`, `frontend-ci.yml`). | `infrastructure-ci.yml` (Trivy image scan + non-root verification), CI static & dependency checks | **GAP → Covered** |
| T9 | **R** (Repudiation) | Gateway Service (TB1, S2) | A player or attacker performs unauthorized or destructive API requests (or probes endpoints) and denies it; no structured evidence exists (`A16`). | `GatewayAuditFilter` + `SecurityAuditLogger` emit one ASCII-safe JSON line per non-health request (`ts`, `event`, `user`, `resource`, `outcome`, `correlationId`, `method`, `status`), propagate `X-Correlation-Id`, redact `sub` on `401`, and never log raw JWTs (`#149`). | `SecurityAuditLoggerTest`, `GatewayAuditFilterIntegrationTest` | **GAP → Covered** |
| T10 | **R** (Repudiation) | Auth Service (`POST /api/auth/login`, `/registrations`, `/refresh`, `/logout`, S3, S4, S18) | Someone registers, logs in, fails repeated logins, or revokes a session and denies it; operators cannot trace authentication events (`A1`, `A16`). | `LoginController`, `RefreshController`, `LogoutController`, and `RegistrationController` emit structured JSON audit events via `SecurityAuditLogger` with `X-Correlation-Id` and never log passwords, JWTs, cookies, or confirmation codes (`#149`). | `SecurityAuditLoggerTest`, `AuthAuditLoggingIntegrationTest` | **GAP → Covered** |
| T11 | **I** (Information Disclosure) | All Backend Services (S2, S6–S8) | Internal stack traces, SQL errors, or class names leak to clients on malformed or unauthorized requests (`A10`, `A18`). | Centralized `GlobalExceptionHandler` & `SecurityErrorHandler` return sanitized RFC 7807 `ProblemDetail` JSON without stack traces. | `ErrorHandlingAutoConfigurationTest`, `ErrorResponseTest` | **Covered** |
| T12 | **I** (Information Disclosure) | Auth Service (`POST /api/auth/registrations`, S3, A13) | Registration confirmation codes are written to `auth-service` application logs in dev/CI mode (`gameplay-smoke.sh` reads them from logs), exposing codes to anyone with log access (`A13`). | SMTP mail sender supported for production (`SmtpEmailSender`); log-fallback mode is strictly restricted to local dev and CI smoke tests. | `MailConfigurationTest`, `SmtpEmailSenderTest` | **Partial** (SMTP path tested; log-fallback mode disabled in production via `MAIL_MODE=smtp`) |
| T13 | **I** (Information Disclosure) | PostgreSQL Data Stores (TB2, S11, A1, A10) | Someone gaining access to database volumes or backups reads stored account credentials or PII (`A1`, `A2`, `A10`, `A17`). | Passwords and confirmation codes are BCrypt-hashed, refresh tokens are SHA-256 hashed, and `email` in `account` and `registration_attempt` is encrypted at rest with AES-256-GCM (`EmailEncryptionConverter`, `EmailCryptoService`) using a per-installation `email_encryption_key` mounted secret file. | `AccountServiceTest`, `RefreshTokenServiceTest`, `EmailCryptoServiceTest`, `EmailEncryptionIntegrationTest` | **Partial → Covered** |
| T14 | **I** (Information Disclosure) | Developer Workstation (TB5, S20, A14, A18) | A developer accidentally exposes `.env`, TLS private keys, or secrets to an AI coding agent or commits them to Git (`A3`, `A11`, `A14`). | `.gitignore` excludes `.env`, `infrastructure/runtime/tls/`, `jwt-secret.txt`, `db-passwords/`, and `email-encryption-key.txt`; `infrastructure-ci.yml` verifies generated secret material is git-ignored and untracked. | `infrastructure-ci.yml` ("Verify generated TLS material is ignored") | **Partial** (Git ignore verified in CI; developer discipline required for AI agent context) |
| T15 | **D** (Denial of Service) | Gateway & Public Auth Endpoints (S2, S3, S19, A15) | An automated script floods `/api/auth/registrations`, `/api/monsters`, or `/api/encounters/{id}/battles`, exhausting CPU/DB connections or growing the in-memory login Bucket4j map (`A15`). | Configurable per-IP Bucket4j `GatewayRateLimitFilter` returning `429` + `Retry-After` + RFC 7807 `ProblemDetail` (with bounded IP map), bounded `LoginAttemptLimiter` with idle-first + oldest-accessed eviction, and confirmation attempt limit (`RegistrationService`). | `LoginAttemptLimiterTest`, `RegistrationServiceTest`, `GatewayRateLimitFilterIntegrationTest` | **Partial → Covered** |
| T16 | **D** (Denial of Service) | Flow 32–33 (Auth → Player → Monster onboarding, S9, A15) | Transient downtime of Player or Monster Service leaves newly confirmed accounts stuck in a broken/half-initialized state (`A5`, `A6`, `A15`). | Transactional outbox pattern (`shared-outbox`) retries cross-service onboarding calls safely until accepted. | `OutboxRelayIntegrationTest`, `RegistrationServiceIntegrationTest` | **Covered** |
| T17 | **E** (Elevation of Privilege) | Flow 12–31 (Player, Monster, Encounter APIs, S6–S8) | An authenticated player accesses or modifies another player's profile, monsters, team, or battle history by guessing IDs (`A5`–`A9`). | Every service derives `accountId` from the verified JWT `sub` claim and enforces ownership checks on all queries/mutations. | `TeamServiceTest`, `MonsterControllerTest`, `EncounterControllerTest`, `PlayerSecurityIntegrationTest`, `infrastructure/tests/gameplay-smoke.sh` | **Covered** |
| T18 | **E** (Elevation of Privilege) | Flow 2, 4–6 (Stolen Access Token, S5, A4) | An attacker who steals a valid JWT access token continues acting as the victim after logout (`A4`, `A6`–`A9`). | Short-lived stateless JWT access tokens (15m TTL) + refresh token revocation on logout; no server-side access-token denylist. | `AccessTokenIssuerTest`, `RefreshSessionIntegrationTest` | **Partial** (token expiration & logout refresh revocation are tested; stolen access token remains valid until `exp`) |
| T19 | **T / I** (Tampering / Info Disclosure) | Flow 1, 7a–7d (Frontend Browser & Session Cookies, TB1, S1, S18) | A malicious site triggers cross-site requests (CSRF) or injected script (XSS) to steal session cookies or act as a logged-in player (`A4`, `A17`). | Refresh cookie is `HttpOnly` + `Secure` + `SameSite=Strict` (schemeful same-site across `https://localhost:3000` and `https://localhost:8080`); React auto-escapes rendered text; explicit Gateway CORS origin allowlist (`allowCredentials: true`, no wildcard origin `*`; defaults `https://localhost:3000` and local Vite dev `http://localhost:5173`, with `allowedHeaders: "*"`); standalone Frontend Nginx enforces `Content-Security-Policy` (`connect-src 'self' https://localhost:8080`), `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy: no-referrer`. | `RefreshSessionIntegrationTest` (cookie flags), `GatewayCorsTests`, Frontend Vitest session tests, `infrastructure-ci.yml` ("Verify Frontend HTTPS, security headers, and Gateway CORS" — checks CSP, `X-Content-Type-Options`, `X-Frame-Options`, and CORS) | **Partial → Covered** |
| T20 | **D** (Denial of Service) | Flow 35 (`POST /internal/battles`, Simulator Service, S10, A15) | A degenerate monster matchup causes an infinite battle loop or ability-stacking stall, hanging Simulator and Encounter threads (`A15`). | Deterministic `SplitMix64` simulation capped at `MAX_ROUNDS = 10` (`BattleService`) with anti-stacking guards across utility classes, an exact integer HP% Round-10 tiebreaker, unique-team validation, and `SCOPE_internal` access control. | `BattleServiceTest`, `BattleBalanceTest`, `BattleControllerTest` | **Covered** |
| T21 | **T / I** (Tampering / Info Disclosure) | Flow 36–39 (Services ↔ PostgreSQL, TB2, S11, A10) | Crafted user input injects SQL into persistence queries to read or modify arbitrary database rows (`A1`, `A5`–`A10`). | All services use Spring Data JPA parameterized queries and Flyway-managed schemas; no dynamic string-concatenated SQL. | `MonsterRepositoryTest`, `PlayerRepositoryTest`, `EncounterPersistenceTest`, `RegistrationServiceIntegrationTest` | **Covered** |

## Risk Rating & Decisions (Closed Gaps & Remaining Partial Rows)

Every originally `GAP` or `Partial` row is rated below on its **residual risk after existing controls**:

| Threat | Status | Likelihood | Impact | One-Line Reason | Decision |
|---|---|---|---|---|---|
| **T9, T10** (No security audit logs in Gateway & Auth) | **GAP → Covered** | **High → Low** | **High → Low** | Closed by `#149`: structured JSON audit logging in Gateway and Auth with `X-Correlation-Id` propagation, secret exclusion, and log-injection tests. | **Mitigated (`#149`):** Verified by `SecurityAuditLoggerTest`, `GatewayAuditFilterIntegrationTest`, and `AuthAuditLoggingIntegrationTest`. |
| **T2** (Shared default `JWT_SECRET` fallback) | **Partial → Covered** | **High → Low** | **High → Low** | Closed by `#182`: each installation generates its own 48-byte random `jwt_secret` mounted secret file and the shared fallback was removed. | **Mitigated (`#182`):** Verified by `JwtDecoderFactoryTest`, `JwtSecurityAutoConfigurationTest`, and `infrastructure-ci.yml`. |
| **T8** (No automated SAST / dependency / image scanning in CI) | **GAP → Covered** | **Medium → Low** | **High → Low** | Closed by `#144`/`#148`: Trivy container image scanning (`CRITICAL,HIGH`), static/dependency scanning in CI, and non-root execution checks across all images. | **Mitigated (`#144`, `#148`):** Verified by `infrastructure-ci.yml`, `backend-ci.yml`, `frontend-ci.yml`, and [trivy-results_final.txt](trivy/trivy-results_final.txt). |
| **T5** (Frontend HTTP `3000:80`; no untrusted-cert test) | **Partial → Covered** | **Medium → Low** | **High → Low** | Closed by `#144`/`#148`: Frontend Nginx serves HTTPS/TLS (`3000:8080`) with a dedicated CA-signed cert; CI verifies plaintext HTTP and untrusted certificates are rejected. | **Mitigated (`#144`, `#148`):** Verified by `infrastructure-ci.yml`. |
| **T19** (Frontend missing CSP & browser security headers) | **Partial → Covered** | **Low → Low** | **Medium → Low** | Closed by `#144`/`#148`: Frontend Nginx sends `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy: no-referrer` on all responses. | **Mitigated (`#144`, `#148`):** Verified by `infrastructure-ci.yml` (CSP, `X-Content-Type-Options`, `X-Frame-Options`, CORS), `GatewayCorsTests`, and `RefreshSessionIntegrationTest`. |
| **T15, T1** (Unthrottled Gateway; unbounded login bucket map; multi-email stuffing) | **Partial → Covered** | **High → Low** | **Medium → Low** | Closed by `#148`: bounded `LoginAttemptLimiter` eviction plus configurable per-IP `GatewayRateLimitFilter` returning `429` + `Retry-After` on all public routes. | **Mitigated (`#148`):** Verified by `LoginAttemptLimiterTest` and `GatewayRateLimitFilterIntegrationTest`. |
| **T7** (Unencrypted JDBC + default dev DB passwords) | **GAP → Covered** | **Low → Low** | **High → Low** | Closed by `#144`/`#148`: all 4 PostgreSQL containers enforce `ssl=on` with per-DB certs, JDBC uses `sslmode=verify-full`, and passwords come from 4 per-DB mounted secret files. | **Mitigated (`#144`, `#148`):** Verified by `infrastructure-ci.yml` (`SHOW ssl;` = `on` and active `pg_stat_ssl` connections). |
| **T13** (Plaintext PII `email` in Auth DB) | **Partial → Covered** | **Low → Low** | **High → Low** | Closed by `#144`/`#148`: passwords/codes (BCrypt), refresh tokens (SHA-256), and `email` (AES-256-GCM via `EmailEncryptionConverter` + mounted secret file) are all protected at rest. | **Mitigated (`#144`, `#148`):** Verified by `EmailCryptoServiceTest`, `EmailEncryptionIntegrationTest`, `AccountServiceTest`, and `RefreshTokenServiceTest`. |
| **T12** (Confirmation codes logged in dev/CI fallback mail mode) | **Partial** | **Low** | **Medium** | Only applies when `MAIL_MODE=logging` is explicitly used in local dev/CI and an attacker already has container log access. | **Avoid in production:** Enforce `MAIL_MODE=smtp` (`SmtpEmailSender`) in all non-local deployments; revisit if an out-of-band test mailpit replaces log-mode in CI. |
| **T18** (Stolen access token usable until `exp`) | **Partial** | **Medium** | **Medium** | Requires stealing a short-lived (15m) in-memory token first; blast radius is one account until expiration, and refresh tokens are revoked immediately on logout. | **Accept:** Short access-token TTL keeps exposure bounded without adding stateful token lookups to every request; revisit if compliance requires instant sub-minute revocation (e.g., Redis denylist). |
| **T14** (Secrets exposed to AI agent context or Git) | **Partial** | **Low** | **High** | `.gitignore` and CI checks prevent committing TLS keys, JWT secret, DB passwords, and email encryption key, while local prompt hygiene relies on developer discipline. | **Accept with process control:** Never paste `.env`, keystores, or runtime secret files into AI prompts; revisit by adding local pre-commit secret scanning (e.g., `gitleaks`) if team size grows. |

### Closed Gaps & Residual Risk

- **`T9`, `T10` (`#149` — Security Audit Logging):**
  - **Implemented:** `SecurityAuditLogger` (`shared-contracts`), `GatewayAuditFilter` (`gateway-service`), and auth-event logging in `auth-service` (`LoginController`, `RefreshController`, `LogoutController`, `RegistrationController`) with `X-Correlation-Id` propagation.
  - **Verification:** `SecurityAuditLoggerTest` (unit), `GatewayAuditFilterIntegrationTest` (integration), and `AuthAuditLoggingIntegrationTest` (integration). Removing any `SecurityAuditLogger.audit(...)` call causes the corresponding test to fail.
  - **Residual risk:** Audit lines are emitted to standard output via the `"audit"` logger so the application itself cannot edit past records; however, anyone with host or container-runtime access can still modify or discard local container logs. Before production deployment, ship container stdout logs to an external, append-only log collector (e.g., Loki, ELK, or cloud logging).
- **`T2` (`#182`, `#228` — Per-Installation JWT Signing Secret & Least-Privilege Mounts):**
  - **Implemented:** Removed the shared `change-me-development-only-jwt-secret` fallback from `backend/compose.yaml` (included by root `compose.yaml`) and `backend/.env.example`; the `tls-init` image defaults to `USER init` (UID 1000), while Compose maps `LOCAL_UID`/`LOCAL_GID` (default `1000:1000`) for host bind-mount ownership. Initialization rejects UID 0, generates a random 48-byte `jwt_secret` (`infrastructure/runtime/jwt-secret.txt`, git-ignored), and stages per-service read-only mount directories (`infrastructure/runtime/mounts/<service>/secrets`) so `gateway-service` and PostgreSQL containers never receive `jwt_secret` and no container ever receives `ca.key`.
  - **Verification:** `JwtDecoderFactoryTest`, `JwtSecurityAutoConfigurationTest`, and `infrastructure-ci.yml` ("Verify least-privilege TLS and secret mounts").
  - **Residual risk:** On POSIX hosts, files staged for non-root service UIDs are mode `0644` and staged directories are mode `0755`; source secrets and the directly mounted frontend private key are also made readable. Any local user able to traverse `infrastructure/runtime/` can therefore read staged TLS passwords/private-key material, JWT and email-encryption keys, database credentials, and the frontend private key; read-only, per-service Compose mounts limit container access but do not protect host files. `ca.key` is not staged or chmodded to `0644`. Windows Docker Desktop mode bits do not reliably enforce host access, which is governed by Windows ACLs. This local-development setup does not guarantee owner-only host permissions across platforms; restrict host account/ACL access and use a platform secret manager in production.
- **`T8` (`#144`, `#148`, `#228` — Automated CI Vulnerability, Digest Pinning & Non-Root Verification):**
  - **Implemented:** Automated Trivy container image scanning (`CRITICAL,HIGH`, `--ignore-unfixed`, `--exit-code 1`) across all 9 unique built images (`6` backend services, hardened `backend-postgres:17.11-alpine` with `su-exec` replacing `gosu`, `backend-tls-init`, and standalone `frontend`; `0` vulnerabilities recorded in [trivy-results_final.txt](trivy/trivy-results_final.txt)), 100% exact-version + multi-arch SHA-256 image pinning (`alpine:3.25.0`, `postgres:17.11-alpine`, `node:24.24.0-alpine`, `maven:3.9.11-eclipse-temurin-21-alpine`, `locustio/locust:2.37.10`) with zero floating `apk upgrade`, SpotBugs + FindSecBugs SAST, `npm audit`, and non-root execution across all containers (`app`, `postgres`, `nginx`, `init`).
  - **Verification:** `infrastructure-ci.yml`, `backend-ci.yml`, `frontend-ci.yml`, and [trivy-results_final.txt](trivy/trivy-results_final.txt).
  - **Residual risk:** Zero-day or unfixed upstream CVEs (`--ignore-unfixed`) are not blocked until an upstream patch exists; mitigate in production by running scheduled daily image rescans and timely pinned base-image updates.
- **`T5`, `T19` (`#144`, `#148`, `#228` — Frontend HTTPS/TLS, Non-Root & Security Headers):**
  - **Implemented:** Frontend runs as non-root (`USER nginx` on pinned `alpine:3.25.0`), serves HTTPS/TLS 1.2/1.3 (`3000:8080`) using its own CA-signed certificate (`frontend/server.crt`), and sets `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy: no-referrer` on all responses.
  - **Verification:** `infrastructure-ci.yml` (non-root UID check, positive HTTPS + `Content-Security-Policy` / `X-Content-Type-Options` / `X-Frame-Options` / Gateway CORS assertions, plaintext HTTP rejection on `8080` and `3000`, negative untrusted-certificate rejection; `Referrer-Policy` is configured in `frontend/nginx.conf` though not explicitly asserted in CI).
  - **Residual risk:** `style-src` permits `'unsafe-inline'` for React inline style attributes (progress bars/animations) as well as Google Fonts (`https://fonts.googleapis.com`, paired with `font-src 'self' https://fonts.gstatic.com`), while `script-src 'self'` strictly blocks inline scripts; default Gateway CORS also includes local Vite dev origin `http://localhost:5173` and `allowedHeaders: "*"` (remove dev HTTP origins in production); local dev uses a self-signed CA that must be replaced by a publicly trusted CA (e.g., Let's Encrypt) and `Strict-Transport-Security` (HSTS) in public internet deployments.
- **`T15`, `T1` (`#148` — Bounded Login Throttling & Gateway Rate Limiting):**
  - **Implemented:** Bounded `LoginAttemptLimiter` in `auth-service` (evicting idle buckets first, then oldest-accessed entries at `maxBuckets`) and configurable per-IP `GatewayRateLimitFilter` in `gateway-service` returning `429 Too Many Requests` + `Retry-After` + RFC 7807 `ProblemDetail` JSON (ordered right after `GatewayAuditFilter` so rejections are audited).
  - **Verification:** `LoginAttemptLimiterTest` (unit) and `GatewayRateLimitFilterIntegrationTest` (integration).
  - **Residual risk:** Rate-limit buckets are stored in-memory per Gateway replica and keyed by TCP remote IP; behind a multi-replica load balancer or against a large botnet, move bucket state to a shared store (e.g., Redis) and pair with upstream WAF/DDoS protection.
- **`T7` (`#144`, `#148`, `#228` — PostgreSQL TLS, Non-Root & Per-DB Secrets):**
  - **Implemented:** All 4 PostgreSQL 17.11 containers run as non-root `USER postgres` (UID `70`) with `ssl=on` and dedicated CA-signed certificates; all 4 backend services connect using `sslmode=verify-full&sslrootcert=/run/tls/ca.crt`; hardcoded fallback DB passwords were removed in favor of 4 random per-DB secrets (`*_db_password`) staged read-only per service.
  - **Verification:** `infrastructure-ci.yml` ("Validate generated TLS stores", "Verify PostgreSQL TLS is enabled" verifying `SHOW ssl;` = `on` and active `pg_stat_ssl` connections, "Verify all containers run in non-root user mode", plus `gameplay-smoke.sh`).
  - **Residual risk:** Local DB password files live on the host filesystem under `infrastructure/runtime/db-passwords/`; in production, inject and rotate database credentials via an external secret manager and restrict `pg_hba.conf` to `hostssl` only.
- **`T13` (`#144`, `#148` — Database Encryption at Rest for Sensitive Data):**
  - **Implemented:** Passwords and confirmation codes are BCrypt-hashed, refresh tokens are SHA-256 hashed, and `email` in `account` and `registration_attempt` is encrypted at rest using AES-256-GCM with domain-separated HMAC-SHA256 synthetic IVs (`EmailEncryptionConverter`, `EmailCryptoService`) keyed by a per-installation `email_encryption_key` mounted secret file.
  - **Verification:** `EmailCryptoServiceTest` (unit), `EmailEncryptionIntegrationTest` (integration, asserting raw SQL never stores plaintext email), `AccountServiceTest`, and `RefreshTokenServiceTest`.
  - **Residual risk:** Deterministic encryption allows equality matching across `account` and `registration_attempt` if an attacker has raw DB access during the brief window before registration confirmation deletes the attempt; non-PII gameplay tables rely on host/cloud volume encryption in production, and `email_encryption_key` should be managed and rotated via an external KMS (using versioned prefixes `v1:`, `v2:`, ...).