# Monster Tamers

Monster Tamers is a web application for collecting monsters, building teams,
exploring encounters and participating in battles.

## Group: OMB

| Name | Email |
|---|---|
| Olzhas Jalmukhambetov | o.jalmukhambetov@studenti.unipi.it |
| Martin Thomas Waxenberger | m.waxenberger@studenti.unipi.it |
| Benjamin Luis Spada | b.spada@studenti.unipi.it |

The project is organized as a monorepo with:

- TypeScript, React, Vite and Tailwind CSS frontend
- Java 21 and Spring Boot microservices
- PostgreSQL databases owned by individual services
- HTTPS communication through an API Gateway
- Docker Compose for the backend environment
- Maven, Vitest and ESLint verification
- GitHub Actions CI workflows

## Repository layout

```text
monster-tamers/
├── frontend/                 React frontend
├── backend/                  Spring Boot microservices
├── infrastructure/           TLS scripts and infrastructure documentation
├── docs/requirements/        Project requirements
├── docs/architecture/        Architecture documentation
├── .github/workflows/        CI workflows
└── README.md
```

## Architecture

The following diagram shows the implemented microservice architecture,
including direct internal service calls and service-owned databases.

![Planned Monster Tamers microservice architecture](docs/architecture/architecture.svg)

Only the Gateway is exposed publicly by the backend Docker Compose stack.
Internal services communicate directly over the private Docker network using
**Mutual TLS (mTLS)** (`server.ssl.client-auth=need`), short-lived `SCOPE_internal`
service JWTs, and per-service Resilience4j circuit breakers; their APIs and
databases are not exposed publicly. See the full
[Architecture & Security Smells Audit](docs/requirements/security/THREAT_MODEL.md#architecture--security-smells-audit-issue-105).

Simulator is a separate service by design. It is a stateless, CPU-bound
rules engine: it can be scaled independently of Encounter, which owns state
and a database; it can be reused outside Encounter (balance runs, replays);
and balance changes are released without redeploying Encounter. The
trade-off is one extra internal network call per battle.

## OpenAPI specifications

Committed OpenAPI snapshots are available under
[docs/openapi/](docs/openapi/). They document the Gateway and the service
endpoints that can currently be tested:

- [API Gateway](docs/openapi/gateway.yaml)
- [Auth Service](docs/openapi/auth.yaml)
- [Player Service](docs/openapi/player.yaml)
- [Monster Service](docs/openapi/monster.yaml)
- [Encounter Service](docs/openapi/encounter.yaml)
- [Simulator Service](docs/openapi/simulator.yaml)

When the backend is running, Springdoc also serves the generated specifications
at `/v3/api-docs` for each service. The Gateway exposes the routed documents
listed in [Verify HTTPS routing](#verify-https-routing). The committed files
are suitable for review without starting the application; the generated
documents are the runtime source of truth if an endpoint changes.

## Implementation status

Current progress can be seen in the associated GitHub issues and the Project.
The status below follows the delivery structure and user-story numbering from
the `Acceptance-Criteria.pdf` used for this submission. The assessment refers
to the acceptance criteria, not only to whether a screen or backend class
exists:

- **Implemented** means the acceptance criterion is covered by the current
  implementation.
- **Partially implemented** means that a UI, backend path or mock exists, but
  the complete end-to-end criterion is not yet covered.
- **Not implemented** means that the required behaviour is not currently
  available.

The frontend uses a hybrid service layer. Authentication, monster collection,
monster species catalogue, teams, encounter lists/details, starting a battle,
battle history, monster details and stat-point spending call the real
Gateway. Player progress is composed by the Player Service from the Monster and
Encounter Services.

### First delivery: 15.11.26

#### Account & Progress

- **US-01 - Create an account: Implemented.** Registration and confirmation
  are available through the frontend and Auth Service. Accounts are persisted
  with unique identifiers, and account creation triggers player/collection
  initialization.
- **US-02 - Log in: Implemented.** The login form calls the Auth Service
  (protected by per-email Bucket4j login throttling), receives a short-lived
  in-memory JWT access token alongside a rotating `HttpOnly`, `Secure`,
  `SameSite=Strict` refresh cookie, restores sessions on startup, renews
  expired access tokens transparently, revokes refresh sessions on logout, and
  protects the game routes.
- **US-03 - Have my progress available when I return: Implemented.** The
  Player Service composes the player's progress (collection and team size,
  pending stat points, cleared encounters, wins and losses, final boss) from
  the persisted Monster and Encounter data. The home and profile pages load it
  through `GET /api/players/me/progress`, so it is available after logging in
  again.

#### Monster Collection

- **US-06 - Receive an initial set of monsters: Implemented.** The backend
  atomically initializes an account's collection once (`account_collection_init`)
  with three distinct non-boss starter classes (1 Fighter, 1 Guardian, and
  1 Shaman or Trickster, excluding boss-only species); the frontend loads the
  collection through the Gateway.
- **US-09 - View the monsters I own: Implemented.** The collection page lists
  the authenticated player's monsters using the real Monster Service.
- **US-10 - Browse all monsters available in the game: Implemented.**
  The Monster Service exposes `/api/monsters/species` (and
  `/api/monsters/species/{speciesId}`) backed by the `monster_species`
  catalogue table, and the frontend Monsters page (`/monsters`) displays all
  monster species in the game with search and class filtering.
- **US-11 - View a monster's image and characteristics: Implemented.** The
  collection and detail pages show images, classes, stats, skills, traits and
  progression, all loaded from the real Monster Service through the Gateway.
- **US-12 - Add an earned or captured monster to the collection:
  Implemented.** A victory can grant an egg: the Encounter Service asks the
  Monster Service to hatch a new monster into the account's collection,
  persists the reward with the battle and returns it in the battle result.
  Regular encounters hatch non-boss class-matched eggs, while Frostpeak Summit
  exclusively drops the boss-only Frost Titan at a 25% chance.

#### Teams

- **US-14 - Create a team from the collection: Implemented.** The team page
  loads and saves the authenticated player's team through the real Monster
  Service.
- **US-15 - Replace or remove monsters in the team: Implemented.** The team
  editor supports changing the selected monsters and persists the new team.
- **US-16 - Validate the selected team: Implemented.** Client-side validation
  gives immediate feedback, the start button is disabled for invalid teams,
  and the backend remains authoritative when a battle is requested.

#### Encounters

- **US-17 - View encounters and their characteristics: Implemented.** The
  encounter list and detail pages use the Encounter Service through the
  Gateway.
- **US-18 - Start an encounter with the selected team: Implemented.** A valid
  team can start a battle from the preparation page and the result page is
  opened after the battle response.
- **US-19 - Resolve an encounter according to the game rules: Implemented.**
  Encounter orchestration and the deterministic Simulator Service (`SplitMix64`
  PRNG) calculate victory or defeat, rounds and battle events using Agility turn
  order, Accuracy-vs-Agility hit/dodge/crit rolls, distinct class abilities
  (Fighter focus/crit, Guardian armor and Shield Wall, Shaman Healing Aura,
  Trickster disruption/blind) with anti-stacking guards, and an exact integer
  HP% Round-10 tiebreaker.
- **US-20 - See encounter-result details: Implemented.** The battle-result
  page presents the outcome, participants, rounds and event report returned
  by the battle flow.

#### History & Integrity

- **US-23 - View previous encounters: Implemented.** The history page and
  filtering UI load persisted battles newest-first from the Encounter Service
  through the Gateway.
- **US-24 - View details of a previous encounter: Implemented.** The history
  detail page loads persisted battle results and event logs from the Encounter
  Service by battle ID, showing a not-found state for unknown IDs.

#### Player Interface

- **US-28 - Perform the main game actions through a simple interface:
  Implemented.** The React application provides navigable pages and controls
  for authentication, collection, teams, encounters, battles, history and
  profile, with responsive layout and error/loading states.

### Final delivery: 15.12.26

#### Account & Progress

- **US-05 - Protect account data: Implemented.** Backend services validate JWT
  identity and scope account-owned queries and mutations to the authenticated
  account. Unauthorized requests are rejected and security behaviour is
  covered by backend tests.

#### History & Integrity

- **US-25 - Protect collection, history and progress from tampering or loss:
  Implemented.** Service-owned PostgreSQL persistence, ownership checks,
  service-to-service JWT authentication on `/internal/**`, validation,
  input/error handling and persisted battle-history lookup are complemented by
  database `CHECK`/`UNIQUE` invariants, deterministic `PESSIMISTIC_WRITE` row
  locking (deadlock-free `ORDER BY id` XP grants, stat-point spending, team
  updates), atomic idempotency guards (`account_collection_init`, player
  `ON CONFLICT DO NOTHING`, monotonic encounter-progress upserts), narrowed
  transaction boundaries, and server-authoritative boss-only species gating.

### Our requirements: 15.12.26

#### Monster Collection

- **US-30 - View monster classes: Partially implemented.** Class badges,
  descriptions and class-based information are shown on monster and profile
  screens, but there is no dedicated class page with the specified progression
  view.
- **US-31 - Level up a monster and choose a stat: Implemented.**
  Battles grant XP to every team monster (scaled by its Talent), each level
  gained awards one stat point, and the detail page spends points through
  `POST /api/monsters/{monsterId}/stat-points`. Levels, XP, points and the
  upgrade history are persisted by the Monster Service.

#### Player Interface

- **US-29 - View player profile: Implemented.** A profile page displays name,
  collection, team, wins, losses and encounter progress, all supplied by the
  authenticated Player Service.

### Nice to have: 15.12.26

#### Account & Progress

- **US-04 - Choose or update player name and avatar: Not implemented.**
  The profile avatar is currently static and there is no persisted name/avatar
  editing flow.

#### Monster Collection

- **US-07 - Choose the first monster: Not implemented.** Initial monsters are
  generated automatically; there is no starting-monster selection screen.
- **US-08 - Choose a faction or starting affiliation: Not implemented.**
  Factions or equivalent affiliations are not modelled.
- **US-13 - Improve or customize monsters: Partially implemented.** XP,
  level-ups and stat allocation are persisted by the backend and used by the
  frontend, but the class-specific skill-tree/customization flow (for example
  renaming) is not implemented.

#### Encounters

- **US-21 - Leave or escape an encounter: Not implemented.** Battles currently
  resolve as an automated request; there is no active encounter state with an
  escape action.
- **US-22 - Choose attack or capture actions: Not implemented.** The current
  simulator generates battle events automatically and does not accept player
  attack/capture choices.

#### Social & Engagement

- **US-26 - Add and manage friends: Not implemented.** No social page or
  friend-management service exists.
- **US-27 - Challenge a friend: Not implemented.** Friend challenges and a
  multiplayer encounter mode are not implemented.

### Cross-cutting implementation status

This section assesses the remaining delivery-wide requirements separately from
the user stories above.

#### Architecture & repository

**Delivered**

- The backend is split into independently built Spring Boot services for
  Gateway, Auth, Player, Monster, Encounter and Simulator.
- Docker Compose builds the backend services and their PostgreSQL databases.
- Services expose REST endpoints, enforce Mutual TLS (mTLS) and Resilience4j
  circuit breakers on internal communication in the Compose environment, and
  keep service-owned persistent state.
- The Gateway is the public backend entry point (with explicit timeouts,
  per-service circuit breakers, rate limiting, and audit logging). The frontend
  is configured to call the Gateway rather than internal services or databases.
- The repository contains a README with installation, build, run and testing
  instructions.
- The frontend container is part of the Compose stack and proxies `/api` to
  the Gateway, so the complete architecture is started by one Compose command.
- Docker images run as the non-root `app` user, and `tls-init` generates
  per-installation random secrets and `serverAuth,clientAuth` certificates for
  every service.

#### Documentation and required project artifacts

**Delivered**

- The README contains setup, build, run, testing, implementation-status and
  architecture information.
- OpenAPI specifications are committed for the Gateway and the backend
  services, and runtime Springdoc endpoints are available.
- The planned architecture is documented as an image.
- GitHub Actions workflow YAML files exist for backend, frontend and
  infrastructure verification.
- A committed project backlog with the final acceptance criteria and explicit
  story dependencies

**Still missing**

- A final report in PDF format.
- Bruno/Postman-compatible component or integration test collections exported
  as JSON.
- Locust performance-test files.
- The OpenAPI snapshots must be kept synchronized with the final backend
  endpoints as the missing contracts are implemented.

#### Core functionalities

**Delivered**

- Registration, confirmation-code login, JWT sessions and account-owned
  access checks are implemented.
- Initial monster collection creation, personal collection browsing, all-species
  catalogue browsing, team preparation and team-rule validation are
  implemented.
- Encounter catalogue/detail views, backend battle orchestration, simulator
  results, victory/defeat outcomes, persisted battle history and battle-result
  presentation are implemented.
- The frontend provides the prepare-encounter-result-progress flow and
  includes history and profile screens.
- Backend services, rather than a client-provided outcome, calculate the real
  battle result in the integrated flow.
- Battles award XP to every team monster, level-ups grant stat points, and
  stat upgrades are persisted and shown in the monster's upgrade history.
- The player's overall progress is composed by the Player Service from the
  Monster and Encounter Services and survives logout, login and restarts.

**Still missing or incomplete**

- No functional gap is known in the core loop. The remaining mock business
  logic is only used by the mock mode; in HTTP mode the backend is the
  authoritative source for rewards and progress.

#### Testing

**Delivered**

- Component and integration-style tests exist for more than three internal
  services, including valid and invalid input/security cases.
- PostgreSQL Testcontainers integration tests verify database invariants,
  pessimistic locking and concurrent requests across Player, Monster and
  Encounter Services, alongside deterministic combat balance tests
  (`BattleBalanceTest`) in Simulator Service.
- Backend Maven verification, SpotBugs + FindSecBugs static security analysis,
  and frontend lint, test and build commands run in GitHub Actions.
- Infrastructure CI validates TLS material, Compose configuration, image
  building, non-root container execution and HTTPS stack startup.

**Still missing**

- No exported Bruno/Postman-compatible JSON collection currently verifies the
  complete architecture through the Gateway.
- No Locust performance tests currently target the Gateway and core loop.
- The final test evidence still needs explicit coverage of acceptance
  criteria, game-rule validation, ownership checks, encounter outcomes and
  progress persistence through the complete running stack.

#### Security

**Delivered**

- Backend containers run as a non-root user.
- Service certificates, truststores and HTTPS configuration are generated for
  the local Compose environment.
- JWT authentication and account-scoped authorization are implemented.
- Password input is accepted over the HTTPS backend flow, validated and
  stored using the Auth Service's password-hashing mechanism.
- Request validation, normalized email handling and structured error responses
  are covered by backend code and tests.
- Persistent sessions use 256-bit opaque refresh tokens stored as SHA-256 hashes
  in PostgreSQL and delivered exclusively via `HttpOnly`, `Secure`,
  `SameSite=Strict`, `Path=/api/auth` cookies (never returned to frontend
  JavaScript), with single-use rotation, replay protection (reusing a revoked
  token revokes all active tokens of that account) and idempotent server-side
  logout (`POST /api/auth/logout`).
- Short-lived JWT access tokens are kept only in frontend memory (no
  `sessionStorage` persistence) with startup session restore and single-flight
  `401` refresh-and-retry.
- Login brute-force protection limits failed login attempts per normalized email
  using in-memory Bucket4j (`5` failed attempts restored over `15` minutes,
  returning `429 auth.too_many_login_attempts`).
- Service-to-service authentication protects all `/internal/**` endpoints with
  short-lived HS256 service JWTs (`scope=internal`, 60s TTL), rejecting
  anonymous calls (`401`) and regular user access tokens (`403`).

**Still missing or requiring verification**

- Full OAuth2 conformance is not implemented as a separate authorization
  server; the current solution provides JWT bearer authentication.
- Database encryption for sensitive data has not been demonstrated.
- Automated static analysis, dependency vulnerability scanning and Docker
  image scanning for high/critical vulnerabilities are not configured in the
  workflows.
- A final security review must verify sanitization, ownership isolation,
  malicious-input handling and the security-lab requirements against the
  complete deployed stack.

#### Game-state consistency & combat balance

- **Database invariants & concurrency hardening:**
  - `monster-service` (`V20261212_1200__monster_invariants_and_init_guard.sql`): enforces `CHECK` bounds on monster stats, accuracy (`1..100`), pending points (`<= level - 1`), and per-level XP; guards starter initialization with `account_collection_init` (`INSERT ... ON CONFLICT DO NOTHING`); and uses `PESSIMISTIC_WRITE` row locks (ordered by `id ASC` for multi-monster XP grants) on stat spending, XP awards, and team replacement.
  - `encounter-service` (`V20261212_1200__encounter_invariants.sql`): enforces `CHECK` constraints on progress statuses, battle outcomes/rounds, opponent levels/classes, and reward classes; updates `account_encounter_progress` via atomic monotonic upserts (`markCleared`, `unlockIfLocked`) that never regress `cleared`; and keeps downstream HTTP calls outside database transactions.
  - `player-service`: creates profiles via atomic `INSERT ... ON CONFLICT DO NOTHING` (`insertIfAbsent`) with bounded nickname-collision retries.
- **Starter & boss-drop balance:**
  - `monster-service` (`V20261212_1400__monster_species_boss_only.sql`): marks Frost Titan (`boss_only = TRUE`), excluding it from starters and regular Guardian eggs; new collections receive 3 distinct non-boss classes (1 Fighter, 1 Guardian, 1 Shaman or Trickster).
  - `encounter-service` (`V20261212_1400__final_boss_egg_reward.sql`): grants Frostpeak Summit victories a 25% egg chance passing `bossOnly = true` on `AddMonsterRequest` for an exclusive Frost Titan drop.
- **Deterministic combat (`simulator-service`):**
  - Uses a seeded `SplitMix64` PRNG (FindSecBugs-safe, no `java.util.Random`), class-scaled opponent/boss stats, Agility turn order, Accuracy-vs-Agility hit/dodge/crit rolls, distinct class mechanics (Fighter focus/crit, Guardian armor + Shield Wall, Shaman Healing Aura, Trickster disruption/blind) with anti-stacking guards, and an exact integer HP% Round-10 tiebreaker. Verified by `BattleServiceTest` and `BattleBalanceTest`.

## Game rules

### Starters, collection & teams

- **Starter collection:** New accounts automatically receive **3 Level-1 monsters** of distinct non-boss classes: **1 Fighter**, **1 Guardian**, and **1 Shaman or Trickster**. Boss-only species (`Frost Titan`) are excluded from starters and regular egg drops.
- **Teams:** A battle team contains **1 to 3 unique monsters** owned by the player in chosen slot order. Duplicate IDs or unowned monsters are rejected server-side.
- **Monster stats:**
  - **Strength** (`≥ 1`) — scales attack damage and Shaman healing.
  - **HP** (`≥ 1`) — maximum health in battle.
  - **Accuracy** (`1–100`) — improves hit chance, disruption chance, and critical-hit chance.
  - **Agility** (`≥ 1`) — determines turn order, improves dodge/defence, and slightly increases critical-hit chance.
  - **Talent** (`80–120`, normally distributed around `100`, fixed at creation) — percentage multiplier applied both to the monster's initial species base stats and to earned battle XP.

### Monster classes & abilities

Each of the four classes has a distinct tactical role, with anti-stacking guards preventing degenerate stall loops:

| Class | Role | Passive / Targeting | Active Ability & Anti-Stacking Guard |
|---|---|---|---|
| **Fighter** | Offense & execution | **+12%** bonus crit chance; **+15%** damage while at `≥ 75%` HP. Prioritizes enemies below `50%` HP before Guardians. | Always takes offensive actions. |
| **Guardian** | Frontline tank | Takes **15% less** incoming damage (`×0.85`). Draws enemy attacks unless a Fighter spots a `< 50%` HP execute target. | **Shield Wall** (4-round cooldown): reduces incoming damage for all living allies by **25%** (`×0.75`) for **2 rounds**. Will not cast if any ally already has an active shield. |
| **Shaman** | Support & sustain | Deals **20% less** basic-attack damage (`×0.80`) as a support trade-off; standard targeting (Guardians first, then first living enemy). | **Healing Aura** (2-round cooldown): heals the most wounded eligible ally below **85% HP** for `10 + Strength + 2 × Level` HP. Healed targets enter a **2-round recovery window** preventing consecutive heals. |
| **Trickster** | Disruption & debuff | Standard targeting when attacking. | **Disruption** (2-round cooldown): targets the highest-threat eligible enemy (`Strength + 2 × Level`) using an Accuracy-vs-Agility roll. On hit, the target **loses its next turn** and is **Blinded (`-20` Accuracy)** for **2 rounds**, then gains **2 full rounds of control immunity**. |

### Combat resolution

Battles are resolved server-side by the stateless **Simulator Service** and are **100% deterministic**: the simulation seed is derived from the encounter ID and the ordered team monster IDs via a `SplitMix64` PRNG, so identical inputs always produce the exact same sequence of events and outcome.

- **Turn order:** At the start of each round, all living combatants act in descending **Agility** order (ties broken by: player side first, then team slot index, then monster ID).
- **Hit / dodge chance:**
  - `hitChance = clamp(70 + (effectiveAccuracy - defenderAgility) / 2, 45%, 98%)`
  - `effectiveAccuracy = Accuracy - 20` while Blinded.
- **Critical hits:**
  - `critChance = clamp(5 + max(0, Accuracy - 50) / 5 + Agility / 20 + (+12 if Fighter), 5%, 40%)`
  - Critical hits deal **150% damage** (at least `+1` over a normal hit).
- **Damage calculation:**
  - `attack = 2 × Strength + 2 × Level`
  - `defence = Level + floor(Agility / 12)`
  - `baseDamage = max(1, attack - defence + variation)` with deterministic `variation ∈ [-3, +3]`
  - Modifiers then apply in order: Fighter healthy bonus (`×115%`), Shaman attack trade-off (`×80%`), critical hit (`×150%`), Guardian armor (`×85%`), and Shield Wall (`×75%`), floored at `1`.
- **Round limit & tiebreaker:** Battles run for at most **10 rounds**. Eliminating all opposing monsters wins immediately. If both sides still have living monsters after Round 10, the side with the higher remaining total HP percentage wins, evaluated with exact integer arithmetic (`playerRemainingHp × enemyMaxHp ≥ enemyRemainingHp × playerMaxHp`; exact ties favor the player).
- **Boss scaling:** Final boss encounters scale opponent stats by **×230% Strength**, **×200% HP**, **+25 Accuracy** (capped at `95`), and **+10 Agility** on top of class-scaled enemy baselines.

### Encounters, XP, leveling & egg drops

Encounters unlock sequentially — clearing an encounter permanently marks it `cleared` and unlocks the next one:

| # | Encounter | Opponents | Base XP (Win / Loss) | Egg Drop (on Victory) |
|---:|---|---|---:|---|
| 1 | **Meadow Scouts** | Meadow Pup (Lv 1 Fighter), Field Mouse (Lv 1 Trickster) | 40 / 10 | 20% — Fighter or Trickster |
| 2 | **Old Quarry** | Rock Cub (Lv 2 Guardian), Quarry Boar (Lv 2 Fighter) | 50 / 13 | 25% — Guardian or Fighter |
| 3 | **Mossy Ruins** | Ruin Wisp (Lv 3 Shaman), Moss Gecko (Lv 3 Trickster), Stone Newt (Lv 3 Guardian) | 60 / 15 | 30% — Shaman or Trickster |
| 4 | **Misty Forest** | Fog Wolf (Lv 3 Fighter), Forest Scout (Lv 3 Trickster), Mist Owl (Lv 4 Shaman) | 70 / 18 | 35% — Fighter, Guardian, or Shaman |
| 5 | **Frostpeak Summit** *(Final Boss)* | Frost Titan (Lv 10 Guardian, Boss-scaled) | 80 / 20 | **25% — exclusive boss-only Frost Titan** |

- **XP & Talent:** Every participating team monster earns `baseXp = 30 + encounterOrder × 10` on victory (`25%` rounded on defeat), multiplied by its Talent: `round(baseXp × Talent / 100)`.
- **Leveling & stat points:** Reaching Level `L + 1` requires `L × 100` XP up to the maximum **Level 10** (where XP resets to `0`). Each level gained grants **+1 pending stat point**, which can be permanently spent on:
  - **+3 Strength**, **+4 Agility**, **+4 Accuracy** (capped at `100`), or **+15 HP**.
- **Egg rewards:** Rolled on victory only. Regular encounters hatch a random non-boss species from the encounter's reward classes; **Frostpeak Summit** exclusively drops the boss-only **Frost Titan** at a 25% chance.

## APPLICATION SETUP

## Requirements

Install the following tools:

- Docker Desktop
- Git
- Java 21
- Node.js 24

Check the required tools:

```powershell
docker --version
git --version
java --version
node --version
npm --version
```

## Quick start

### 1. Clone the repository

```powershell
git clone <repository-url>
cd monster-tamers
```

### 2. Start the application

```powershell
docker compose -f backend/compose.yaml run --rm tls-init && docker compose -f backend/compose.yaml up --build -d --wait
```

`tls-init` generates local TLS certificates inside Docker on the first run and
does nothing if they already exist. The default development TLS password can be
overridden with the `TLS_PASSWORD` environment variable.

`tls-init` also generates a random JWT signing secret for this installation in
`infrastructure/runtime/jwt-secret.txt`. The services do not start without it.

Note that `tls-init` also generates `infrastructure/runtime/email-encryption-key.txt` and `infrastructure/runtime/db-passwords/{auth,player,monster,encounter}.txt`.

The generated certificates, private keys, keystores and password file are
stored under:

```text
infrastructure/runtime/tls/
```

This directory is ignored by Git and must never be committed.

#### If certificates already exist and must be replaced:

Run docker compose -f backend/compose.yaml down, delete infrastructure/runtime/tls/, and run the command again.

The first start builds all images and may take several minutes.

### 3. Open the application

```text
https://localhost:3000
```

## Frontend development

For hot reload, run the Vite development server against the running backend.
Vite proxies `/api` requests to the HTTPS Gateway (`https://localhost:8080`) so
requests remain same-origin and `SameSite=Strict` refresh cookies work
identically to Docker. Trusting the local development CA is still recommended
when opening the Gateway or Swagger UI directly in the browser.

### Trust the local development CA

#### Install only the public CA certificate:

on Windows:
```powershell
Import-Certificate `
  -FilePath infrastructure\runtime\tls\ca.crt `
  -CertStoreLocation Cert:\CurrentUser\Root
```
on mac:
```powershell
security add-trusted-cert -d -r trustRoot -k ~/Library/Keychains/login.keychain-db infrastructure/runtime/tls/ca.crt
```
on linux:
```powershell
sudo cp infrastructure/runtime/tls/ca.crt /usr/local/share/ca-certificates/monster-tamers-ca.crt
sudo update-ca-certificates
```

After, if you are on Firefox (all OSs'):

import `infrastructure/runtime/tls/ca.crt` under `about:preferences#privacy` → **Certificates → View Certificates → Authorities**, then fully quit and reopen Firefox (see [infrastructure/tls/README.md](infrastructure/tls/README.md#trusting-the-local-ca-in-browsers-httpslocalhost3000) for `SEC_ERROR_BAD_SIGNATURE` troubleshooting).

#### Confirm that the certificate was installed:

on Windows:
```powershell
Get-ChildItem Cert:\CurrentUser\Root |
  Where-Object {
    $_.Subject -eq "CN=Monster Tamers Local Development CA"
  } |
  Select-Object Subject, Thumbprint, NotAfter
```
on mac:
```powershell
security find-certificate -c "Monster Tamers Local Development CA" -p ~/Library/Keychains/login.keychain-db | openssl x509 -noout -subject -fingerprint -enddate
```

on Linux:
```powershell
openssl x509 -in /etc/ssl/certs/monster-tamers-ca.pem -noout -subject -fingerprint -enddate
```

#### Never install, share or commit the CA private key:

```text
infrastructure/runtime/tls/ca.key
```

#### If the certificates are regenerated, remove the old CA before importing the new one:

on Windows:
```powershell
Get-ChildItem Cert:\CurrentUser\Root |
  Where-Object {
    $_.Subject -eq "CN=Monster Tamers Local Development CA"
  } |
  Remove-Item

Import-Certificate `
  -FilePath infrastructure\runtime\tls\ca.crt `
  -CertStoreLocation Cert:\CurrentUser\Root
```

on mac:
```powershell
security delete-certificate -c "Monster Tamers Local Development CA" ~/Library/Keychains/login.keychain-db
security add-trusted-cert -d -r trustRoot -k ~/Library/Keychains/login.keychain-db infrastructure/runtime/tls/ca.crt
```

on Linux:
 - Step 1: regenerate certs
```powershell
sudo rm -f /usr/local/share/ca-certificates/monster-tamers-ca.crt
sudo update-ca-certificates --fresh
sudo cp infrastructure/runtime/tls/ca.crt /usr/local/share/ca-certificates/monster-tamers-ca.crt
sudo update-ca-certificates
```
 - Step 2: browser trust store for Chrome and Chromium
```powershell
sudo apt-get install -y libnss3-tools
certutil -d sql:$HOME/.pki/nssdb -A -t "C,," -n "Monster Tamers Local Development CA" -i infrastructure/runtime/tls/ca.crt
certutil -d sql:$HOME/.pki/nssdb -L | grep "Monster Tamers"
```

 - Step 2.1: if certs are regenerated, delete old browser entry before re-importing:
```powershell
certutil -d sql:$HOME/.pki/nssdb -D -n "Monster Tamers Local Development CA"
certutil -d sql:$HOME/.pki/nssdb -A -t "C,," -n "Monster Tamers Local Development CA" -i infrastructure/runtime/tls/ca.crt
```
### Configure the frontend

Create the local frontend environment file:

on Windows:
```powershell
@"
VITE_API_MODE=http
VITE_GATEWAY_BASE_URL=
VITE_API_BASE_URL=/api
VITE_MOCK_LATENCY_MS=0
"@ | Set-Content frontend\.env.local
```

on mac/Linux:
```powershell
cat << 'EOF' > frontend/.env.local
VITE_API_MODE=http
VITE_GATEWAY_BASE_URL=
VITE_API_BASE_URL=/api
VITE_MOCK_LATENCY_MS=0
EOF
```

Do not commit `frontend/.env.local`.

### Start the development server

```powershell
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173` and keep the frontend terminal running.

## Register an account

1. Open `https://localhost:3000`.
2. Select **Create account**.
3. Enter an email address and password.
4. Open another PowerShell terminal.
5. Follow the Auth Service logs:

```powershell
docker compose -f backend/compose.yaml logs -f auth-service
```

6. Find the logged registration confirmation code.
7. Enter the code on the confirmation page.
8. Log in with the registered account.

Press `Ctrl+C` to stop following the logs. This does not stop the containers.

Email delivery is not required for the current local setup because
`MAIL_MODE=logging` writes the code directly to the Auth Service logs.

The same flow through the API, from registration to the first battle, is shown
in the [API example](docs/api-example.md).

## Local addresses

| Component | Address |
|---|---|
| Frontend | `https://localhost:3000` |
| Frontend development server | `http://localhost:5173` |
| HTTPS Gateway | `https://localhost:8080` |
| API base URL | `https://localhost:8080/api` |
| Gateway health | `https://localhost:8080/actuator/health` |
| Swagger UI | `https://localhost:8080/swagger-ui.html` |

Internal microservices and PostgreSQL databases are not published to the host.

## Stop the application

Stop the application while preserving database data:

```powershell
docker compose -f backend/compose.yaml down
```

Remove containers and database volumes:

```powershell
docker compose -f backend/compose.yaml down -v
```

The second command permanently removes local database data.

## Run tests

### Backend

```powershell
cd backend
.\mvnw.cmd clean verify spotbugs:check
```

for mac/Linux:
```powershell
cd backend
./mvnw clean verify spotbugs:check
```

### Frontend

```powershell
cd frontend
npm test
npm run lint
npm run build
```

The backend tests may use Testcontainers, so Docker Desktop must be running.
The frontend tests use the local mock data and do not require the backend.

### Performance

Locust load tests through the Gateway are described in
[performance/README.md](performance/README.md); the latest results are in the
[performance report](docs/performance-report.md).

## Verify HTTPS routing

#### Check the Gateway:

For Windows:
```powershell
Invoke-RestMethod https://localhost:8080/actuator/health
```
for mac/Linux:
```powershell
curl -fsSL https://localhost:8080/actuator/health
```

#### Check the service documentation through the Gateway:

For Windows:
```powershell
Invoke-RestMethod https://localhost:8080/docs/auth/v3/api-docs
Invoke-RestMethod https://localhost:8080/docs/players/v3/api-docs
Invoke-RestMethod https://localhost:8080/docs/monsters/v3/api-docs
Invoke-RestMethod https://localhost:8080/docs/encounters/v3/api-docs
```

for mac/Linux:
```powershell
curl -fsSL https://localhost:8080/docs/auth/v3/api-docs
curl -fsSL https://localhost:8080/docs/players/v3/api-docs
curl -fsSL https://localhost:8080/docs/monsters/v3/api-docs
curl -fsSL https://localhost:8080/docs/encounters/v3/api-docs
```

#### Plain HTTP should be rejected:

For Windows:
```powershell
try {
    Invoke-WebRequest http://localhost:8080/actuator/health
} catch {
    $_.Exception.Message
}
```

for mac/Linux:
```powershell
curl -fsS http://localhost:8080/actuator/health || echo "Plain HTTP rejected as expected"
```

#### Gameplay through the Gateway:

Registers two players, saves a team, checks that another player's monster is
rejected and plays a battle. Infrastructure CI runs the same script. Requires
bash, curl and jq (on Windows use Git Bash or WSL):

```bash
./infrastructure/tests/gameplay-smoke.sh
```

## Security

Never commit:

- `backend/.env`
- `frontend/.env.local`
- `infrastructure/runtime/tls/`
- CA private keys
- service private keys
- PKCS#12 files
- truststores
- TLS passwords
- SMTP credentials

Each developer and reviewer should generate separate local TLS material.

If a credential is displayed in terminal output, chat, source control or a pull
request, revoke it and generate a replacement immediately.

## Additional information

- The default local environment is intended for development and review, not
  production deployment.
- TLS material, environment files and credentials are deliberately generated
  or configured locally and are excluded from Git.
- The frontend's mock-data boundary is documented in
  [frontend/README.md](frontend/README.md); replacing those adapters with
  Gateway calls is the next major integration step.
- More backend and infrastructure details are available in
  [backend/README.md](backend/README.md) and
  [infrastructure/README.md](infrastructure/README.md).

## More documentation

- backend/README.md
- infrastructure/README.md
- [Contribution guidelines](CONTRIBUTING.md)
- docs/requirements/
- docs/architecture/
