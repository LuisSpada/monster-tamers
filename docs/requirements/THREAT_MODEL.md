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
