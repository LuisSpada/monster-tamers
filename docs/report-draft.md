# Monster Tamers â€” Final Report Source Material & Draft Staging

> **Purpose of this file:** This document is a staging/reference file structured around the 13 chapters of the Final Report (GitHub Issue `#122` and sub-issues `#132`, `#137`, `#198`â€“`#209`). It collects **existing information moved out of the repository READMEs** (and pointers to detailed source files such as `THREAT_MODEL.md`, `api-example.md`, and `performance-report.md`) so the READMEs remain concise, operational, and overlap-free without losing any documentation.
>
> **Note for authors:** This is **not** the finished report. Each team member should distill, edit, and write their assigned chapters into the final English PDF delivered in `docs/` while respecting the suggested page lengths. Outdated claims from earlier READMEs (e.g. "Still missing" items that have since been implemented) have been updated to match the current codebase.

---

## 1. Group and Members

- **Sub-issue:** `#198` Â· **Suggested length:** 1 page Â· **Owner:** Olzhas

### Group: OMB

| Name | Email |
|---|---|
| Olzhas Jalmukhambetov | `o.jalmukhambetov@studenti.unipi.it` |
| Martin Thomas Waxenberger | `m.waxenberger@studenti.unipi.it` |
| Benjamin Luis Spada | `b.spada@studenti.unipi.it` |

*(Add group details and member role/contribution summary here when writing the final report.)*

---

## 2. Monsters Overview

- **Sub-issue:** `#199` Â· **Suggested length:** 1â€“2 pages Â· **Owner:** Benjamin

### Existing repo sources to pull from
- **Species catalogue (19 species across 4 classes):** [V20261127_2130__monster_species_and_instance.sql](../backend/monster-service/src/main/resources/db/migration/monster/V20261127_2130__monster_species_and_instance.sql)
- **Boss-only species flag (`Frost Titan`, `boss_only = TRUE`):** [V20261212_1400__monster_species_boss_only.sql](../backend/monster-service/src/main/resources/db/migration/monster/V20261212_1400__monster_species_boss_only.sql)
- **Monster stats, Talent, classes, and abilities:** moved into [Section 5 (Game Rules)](#5-game-rules) below.
- **Pixel-art attributions:** [frontend/ATTRIBUTIONS.md](../frontend/ATTRIBUTIONS.md)

---

## 3. Architecture

- **Sub-issues:** `#200` (Architecture) & `#132` (Assumptions about client-side logic) Â· **Suggested length:** 1â€“3 pages Â· **Owner:** Olzhas *(+ all members for `#132`)*

### Existing diagrams & module references
- Architecture diagram: [docs/architecture/architecture.svg](architecture/architecture.svg)
- Service ports, Gateway routes, database table, and Maven module inventory: [backend/README.md](../backend/README.md)
- Detailed data-flow diagrams (aggregated + individual API calls Arrows 1â€“39): [docs/requirements/security/THREAT_MODEL.md](requirements/security/THREAT_MODEL.md)
- OpenAPI specifications: [docs/openapi/](openapi/) (`gateway.yaml`, `auth.yaml`, `player.yaml`, `monster.yaml`, `encounter.yaml`, `simulator.yaml`)

### Simulator service separation rationale *(moved from `README.md`)*
Simulator is a separate service by design. It is a stateless, CPU-bound rules engine: it can be scaled independently of Encounter, which owns state and a database; it can be reused outside Encounter (balance runs, replays); and balance changes are released without redeploying Encounter. The trade-off is one extra internal network call per battle.

### Architecture & repository summary *(moved from `README.md`, updated)*
- The backend is split into independently built Spring Boot 4 / Java 21 microservices for Gateway, Auth, Player, Monster, Encounter, and Simulator, plus three shared library modules (`shared-contracts`, `shared-web`, `shared-outbox`). Service modules do not depend on another service's implementation module.
- Auth, Player, Monster, and Encounter Services each own a separate PostgreSQL 17 database and named Docker volume (`monster_tamers_auth`, `monster_tamers_player`, `monster_tamers_monster`, `monster_tamers_encounter`) with service-owned Flyway migrations. Services do not read another service's database tables.
- Only the Gateway (`8080`) is exposed publicly by `backend/compose.yaml`; the frontend runs completely outside the `backend` Docker network (either via the standalone Vite dev server on `http://localhost:5173` or the standalone HTTPS Nginx container `frontend/compose.yaml` on `https://localhost:3000`) and talks exclusively to `https://localhost:8080/api`. Internal services communicate directly over the private `backend` Docker network using **Mutual TLS (mTLS)** (`server.ssl.client-auth=need`), short-lived `SCOPE_internal` service JWTs, and per-service Resilience4j circuit breakers; their APIs and databases are not exposed publicly.
- The Gateway is the single public backend entry point (with explicit timeouts, per-service Resilience4j circuit breakers + `503` fallback, configurable per-IP rate limiting, CORS, `X-Correlation-Id` propagation, and structured security audit logging).
- Docker images run as non-root users (`app` for backend services, `USER 101` for unprivileged Nginx frontend), and `tls-init` generates per-installation random secrets and `serverAuth,clientAuth` certificates for every service and PostgreSQL container.

### Game-state consistency & combat balance *(moved from `README.md`)*
- **Database invariants & concurrency hardening:**
  - `monster-service` (`V20261212_1200__monster_invariants_and_init_guard.sql`): enforces `CHECK` bounds on monster stats, accuracy (`1..100`), pending points (`<= level - 1`), and per-level XP; guards starter initialization with `account_collection_init` (`INSERT ... ON CONFLICT DO NOTHING`); and uses `PESSIMISTIC_WRITE` row locks (ordered by `id ASC` for multi-monster XP grants) on stat spending, XP awards, and team replacement.
  - `encounter-service` (`V20261212_1200__encounter_invariants.sql`): enforces `CHECK` constraints on progress statuses, battle outcomes/rounds, opponent levels/classes, and reward classes; updates `account_encounter_progress` via atomic monotonic upserts (`markCleared`, `unlockIfLocked`) that never regress `cleared`; and keeps downstream HTTP calls outside database transactions.
  - `player-service`: creates profiles via atomic `INSERT ... ON CONFLICT DO NOTHING` (`insertIfAbsent`) with bounded nickname-collision retries.
- **Starter & boss-drop balance:**
  - `monster-service` (`V20261212_1400__monster_species_boss_only.sql`): marks Frost Titan (`boss_only = TRUE`), excluding it from starters and regular Guardian eggs; new collections receive 3 distinct non-boss classes (1 Fighter, 1 Guardian, 1 Shaman or Trickster).
  - `encounter-service` (`V20261212_1400__final_boss_egg_reward.sql`): grants Frostpeak Summit victories a 25% egg chance passing `bossOnly = true` on `AddMonsterRequest` for an exclusive Frost Titan drop.
- **Deterministic combat (`simulator-service`):**
  - Uses a seeded `SplitMix64` PRNG (FindSecBugs-safe, no `java.util.Random`), class-scaled opponent/boss stats, Agility turn order, Accuracy-vs-Agility hit/dodge/crit rolls, distinct class mechanics (Fighter focus/crit, Guardian armor + Shield Wall, Shaman Healing Aura, Trickster disruption/blind) with anti-stacking guards, and an exact integer HP% Round-10 tiebreaker. Verified by `BattleServiceTest` and `BattleBalanceTest`.

### Assumptions about client-side logic (`#132`) *(moved from `README.md` & `frontend/README.md`)*
- The frontend supports two API modes configured via `VITE_API_MODE`:
  - **`http` mode (production / integrated Docker stack):** Every operation calls the real backend through the API Gateway â€” authentication, player progress, owned monsters, monster species catalogue, monster progression and stat-point spending, teams, encounters, battles (including egg/XP rewards), and battle history.
  - **`mock` mode:** Local mock business logic in `frontend/src/api/mock/` is used **only** for offline development and automated Vitest tests (`npm test`).
- **Server authority:** Client-side validation (e.g., team-size feedback and disabling the start button for invalid teams) exists strictly for immediate UX feedback. The backend remains the sole authoritative source for team validation, battle simulation, encounter outcomes, XP/level-up/egg rewards, and persisted progress â€” never trusting client-supplied outcomes.
- **Browser state boundaries:** Only the light/dark UI theme preference is stored in `localStorage`. JWT access tokens live solely in JS module memory (`src/api/authSession.ts`), never in `localStorage` or `sessionStorage`.

### Architecture & Security Smells Audit (Issue `#105`) *(moved completely from `THREAT_MODEL.md`)*

*(Note: Per the Functional Requirements specification, `Endpoint-based Interaction` is the only permitted architectural smell.)*

| Category | Smell | Status | Mitigation & Verification |
|---|---|---|---|
| Architecture | Multiple services in one container | **Free** | Each microservice (`gateway`, `auth`, `player`, `monster`, `encounter`, `simulator`) and each of the 4 PostgreSQL databases runs in its own container (`backend/compose.yaml`), and the standalone `frontend` runs in its own separate container (`frontend/compose.yaml`) outside the `backend` network. |
| Architecture | No API gateway | **Free** | `gateway-service` (Spring Cloud Gateway) is the single public backend entry point (`8080:8080`) handling routing, CORS, rate limiting, and audit logging. |
| Architecture | Wobbly service interaction | **Free** | Explicit connect/read timeouts, transactional outbox with exponential backoff (`shared-outbox`) for async onboarding, per-service Resilience4j circuit breakers + `503` fallback in `gateway-service` (`GatewayCircuitBreakerIntegrationTest`), and `ResilientClientInterceptor` (circuit breaker + safe idempotent retries) on internal `RestClient`s (`ResilientClientInterceptorTest`). |
| Architecture | ESB misuse | **Free** | `gateway-service` performs only cross-cutting routing, rate limiting, circuit breaking, CORS, and audit loggingâ€”no business logic or orchestration. |
| Architecture | Shared persistence | **Free** | Strictly database-per-service: 4 isolated PostgreSQL containers, volumes, Flyway schemas, and per-DB credentials; `gateway-service` and `simulator-service` are stateless. |
| Architecture | Single-layer teams | **Free** | Cross-functional 3-person team (Group OMB) working vertically across frontend, backend, and infrastructure. |
| Security | Insufficient Access Control (`â†’ OAuth 2.0`) | **Free** | Spring Security OAuth2 Resource Server (`JwtSecurityAutoConfiguration`) validates JWTs on all protected routes, enforces `SCOPE_internal` on `/internal/**`, and checks per-account ownership from JWT `sub`. |
| Security | Publicly Accessible Microservices (`â†’ API Gateway`) | **Free** | Only `gateway-service` (`8080`) publishes a host port in `backend/compose.yaml`; all internal services and databases stay on the private `backend` Docker network, and the standalone `frontend` (`3000`, `frontend/compose.yaml`) runs outside `backend` and calls `https://localhost:8080/api` directly. |
| Security | Unnecessary Privileges (`â†’ Least Privilege`) | **Free** | Non-root containers (`USER app` / `USER 101`), per-service scoped Docker secrets, and no unencrypted backend `.key` files mounted (healthchecks use `curl --cert-type P12`). |
| Security | Own Crypto Code (`â†’ Established Tech`) | **Free** | Standard libraries/primitives only: BCrypt, Nimbus HS256 JWT, JDK `SHA-256`/`SecureRandom`, and JDK `AES/GCM/NoPadding`. |
| Security | Non-Encrypted Data Exposure (`â†’ Encrypt at Rest`) | **Free** | BCrypt passwords/confirmation codes, SHA-256 refresh tokens, and AES-256-GCM encrypted emails (`EmailEncryptionConverter`, `EmailEncryptionIntegrationTest`). |
| Security | Hardcoded Secrets (`â†’ Externalize Secrets`) | **Free** | Per-installation random Docker secrets (`tls-init`) for TLS password, JWT secret, DB passwords, and email encryption key; git-ignored and verified in CI; no `:change-me` fallbacks in `application.yml` or `compose.yaml`. |
| Security | Non-Secured Service-to-Service Comms (`â†’ Mutual TLS`) | **Free** | Mandatory mTLS (`server.ssl.client-auth=need`, `extendedKeyUsage=serverAuth,clientAuth`) on all 5 internal services, with Reactor Netty & JVM client keystores; verified by positive + negative mTLS checks in `infrastructure-ci.yml`. |
| Security | Unauthenticated Traffic (`â†’ mTLS / OIDC`) | **Free** | Transport-layer mTLS on all internal services plus user JWTs on `/api/**` and `SCOPE_internal` Service JWTs on `/internal/**`. |
| Security | Multiple User Authentication (`â†’ Gateway / SSO`) | **Free** | Only `auth-service` authenticates user credentials and issues tokens; resource servers validate stateless JWTs only. |
| Security | Centralized Authorization (`â†’ Decentralized AuthZ`) | **Free** | Each resource server independently validates JWTs locally and enforces scopes and resource ownership without calling `auth-service` per request. |

---

## 4. User Stories

- **Sub-issue:** `#201` Â· **Suggested length:** 1â€“2 pages Â· **Owner:** Martin

### Backlog artifacts in `docs/`
- Acceptance criteria: [docs/development-verification/Acceptance-Criteria.pdf](development-verification/Acceptance-Criteria.pdf)
- Story dependencies: [docs/development-verification/Story-Dependencies.pdf](development-verification/Story-Dependencies.pdf)
- Bruno API test collections: [tests/bruno/](../tests/bruno/)

### Implementation status *(moved verbatim from `README.md`, updated where stale)*

The status below follows the delivery structure and user-story numbering from `Acceptance-Criteria.pdf`. The assessment refers to the acceptance criteria, not only to whether a screen or backend class exists:

- **Implemented** means the acceptance criterion is covered by the current implementation.
- **Partially implemented** means that a UI, backend path or mock exists, but the complete end-to-end criterion is not yet covered.
- **Not implemented** means that the required behaviour is not currently available.

In `http` mode, authentication, monster collection, monster species catalogue, teams, encounter lists/details, starting a battle, battle history, monster details, and stat-point spending call the real Gateway. Player progress is composed by the Player Service from the Monster and Encounter Services.

#### First delivery: 15.11.26 *(Mandatory)*

**Account & Progress**
- **US-01 - Create an account: Implemented.** Registration and confirmation are available through the frontend and Auth Service. Accounts are persisted with unique identifiers, and account creation triggers player/collection initialization.
- **US-02 - Log in: Implemented.** The login form calls the Auth Service (protected by per-email Bucket4j login throttling), receives a short-lived in-memory JWT access token alongside a rotating `HttpOnly`, `Secure`, `SameSite=Strict` refresh cookie, restores sessions on startup, renews expired access tokens transparently, revokes refresh sessions on logout, and protects the game routes.
- **US-03 - Have my progress available when I return: Implemented.** The Player Service composes the player's progress (collection and team size, pending stat points, cleared encounters, wins and losses, final boss) from the persisted Monster and Encounter data. The home and profile pages load it through `GET /api/players/me/progress`, so it is available after logging in again.

**Monster Collection**
- **US-06 - Receive an initial set of monsters: Implemented.** The backend atomically initializes an account's collection once (`account_collection_init`) with three distinct non-boss starter classes (1 Fighter, 1 Guardian, and 1 Shaman or Trickster, excluding boss-only species); the frontend loads the collection through the Gateway.
- **US-09 - View the monsters I own: Implemented.** The collection page lists the authenticated player's monsters using the real Monster Service.
- **US-10 - Browse all monsters available in the game: Implemented.** The Monster Service exposes `/api/monsters/species` (and `/api/monsters/species/{speciesId}`) backed by the `monster_species` catalogue table, and the frontend Monsters page (`/monsters`) displays all monster species in the game with search and class filtering.
- **US-11 - View a monster's image and characteristics: Implemented.** The collection and detail pages show images, classes, stats, skills, traits and progression, all loaded from the real Monster Service through the Gateway.
- **US-12 - Add an earned or captured monster to the collection: Implemented.** A victory can grant an egg: the Encounter Service asks the Monster Service to hatch a new monster into the account's collection, persists the reward with the battle and returns it in the battle result. Regular encounters hatch non-boss class-matched eggs, while Frostpeak Summit exclusively drops the boss-only Frost Titan at a 25% chance.

**Teams**
- **US-14 - Create a team from the collection: Implemented.** The team page loads and saves the authenticated player's team through the real Monster Service.
- **US-15 - Replace or remove monsters in the team: Implemented.** The team editor supports changing the selected monsters and persists the new team.
- **US-16 - Validate the selected team: Implemented.** Client-side validation gives immediate feedback, the start button is disabled for invalid teams, and the backend remains authoritative when a battle is requested.

**Encounters**
- **US-17 - View encounters and their characteristics: Implemented.** The encounter list and detail pages use the Encounter Service through the Gateway.
- **US-18 - Start an encounter with the selected team: Implemented.** A valid team can start a battle from the preparation page and the result page is opened after the battle response.
- **US-19 - Resolve an encounter according to the game rules: Implemented.** Encounter orchestration and the deterministic Simulator Service (`SplitMix64` PRNG) calculate victory or defeat, rounds and battle events using Agility turn order, Accuracy-vs-Agility hit/dodge/crit rolls, distinct class abilities (Fighter focus/crit, Guardian armor and Shield Wall, Shaman Healing Aura, Trickster disruption/blind) with anti-stacking guards, and an exact integer HP% Round-10 tiebreaker.
- **US-20 - See encounter-result details: Implemented.** The battle-result page presents the outcome, participants, rounds and event report returned by the battle flow.

**History & Integrity**
- **US-23 - View previous encounters: Implemented.** The history page and filtering UI load persisted battles newest-first from the Encounter Service through the Gateway.
- **US-24 - View details of a previous encounter: Implemented.** The history detail page loads persisted battle results and event logs from the Encounter Service by battle ID, showing a not-found state for unknown IDs.

**Player Interface**
- **US-28 - Perform the main game actions through a simple interface: Implemented.** The React application provides navigable pages and controls for authentication, collection, teams, encounters, battles, history and profile, with responsive layout and error/loading states.

#### Final delivery: 15.12.26 *(Mandatory)*

**Account & Progress**
- **US-05 - Protect account data: Implemented.** Backend services validate JWT identity and scope account-owned queries and mutations to the authenticated account. Unauthorized requests are rejected and security behaviour is covered by backend tests.

**History & Integrity**
- **US-25 - Protect collection, history and progress from tampering or loss: Implemented.** Service-owned PostgreSQL persistence, ownership checks, service-to-service JWT authentication on `/internal/**`, validation, input/error handling and persisted battle-history lookup are complemented by database `CHECK`/`UNIQUE` invariants, deterministic `PESSIMISTIC_WRITE` row locking (deadlock-free `ORDER BY id` XP grants, stat-point spending, team updates), atomic idempotency guards (`account_collection_init`, player `ON CONFLICT DO NOTHING`, monotonic encounter-progress upserts), narrowed transaction boundaries, and server-authoritative boss-only species gating.

#### Our requirements: 15.12.26 *(Team-added)*

**Monster Collection**
- **US-30 - View monster classes: Implemented.** Class details and progression information are accessible from the Collection page (issue #215, PR #219); navigation and content have frontend tests.
- **US-31 - Level up a monster and choose a stat: Implemented.** Battles grant XP to every team monster (scaled by its Talent), each level gained awards one stat point, and the detail page spends points through `POST /api/monsters/{monsterId}/stat-points`. Levels, XP, points and the upgrade history are persisted by the Monster Service.

**Player Interface**
- **US-29 - View player profile: Implemented.** A profile page displays name, collection, team, wins, losses and encounter progress, all supplied by the authenticated Player Service.

#### Nice to have: 15.12.26 *(Optional / Green)*

**Account & Progress**
- **US-04 - Choose or update player name and avatar: Not implemented.** The profile avatar is currently static and there is no persisted name/avatar editing flow.

**Monster Collection**
- **US-07 - Choose the first monster: Not implemented.** Initial monsters are generated automatically; there is no starting-monster selection screen.
- **US-08 - Choose a faction or starting affiliation: Not implemented.** Factions or equivalent affiliations are not modelled.
- **US-13 - Improve or customize monsters: Partially implemented.** XP, level-ups and stat allocation are persisted by the backend and used by the frontend, but the class-specific skill-tree/customization flow (for example renaming) is not implemented.

**Encounters**
- **US-21 - Leave or escape an encounter: Not implemented.** Battles currently resolve as an automated request; there is no active encounter state with an escape action.
- **US-22 - Choose attack or capture actions: Not implemented.** The current simulator generates battle events automatically and does not accept player attack/capture choices.

**Social & Engagement**
- **US-26 - Add and manage friends: Not implemented.** No social page or friend-management service exists.
- **US-27 - Challenge a friend: Not implemented.** Friend challenges and a multiplayer encounter mode are not implemented.

---

## 5. Game Rules

- **Sub-issue:** `#137` Â· **Suggested length:** 1â€“2 pages Â· **Owner:** Benjamin

*(Moved verbatim from `README.md`.)*

### Starters, collection & teams

- **Starter collection:** New accounts automatically receive **3 Level-1 monsters** of distinct non-boss classes: **1 Fighter**, **1 Guardian**, and **1 Shaman or Trickster**. Boss-only species (`Frost Titan`) are excluded from starters and regular egg drops.
- **Teams:** A battle team contains **1 to 3 unique monsters** owned by the player in chosen slot order. Duplicate IDs or unowned monsters are rejected server-side.
- **Monster stats:**
  - **Strength** (`â‰¥ 1`) â€” scales attack damage and Shaman healing.
  - **HP** (`â‰¥ 1`) â€” maximum health in battle.
  - **Accuracy** (`1â€“100`) â€” improves hit chance, disruption chance, and critical-hit chance.
  - **Agility** (`â‰¥ 1`) â€” determines turn order, improves dodge/defence, and slightly increases critical-hit chance.
  - **Talent** (`80â€“120`, normally distributed around `100`, fixed at creation) â€” percentage multiplier applied both to the monster's initial species base stats and to earned battle XP.

### Monster classes & abilities

Each of the four classes has a distinct tactical role, with anti-stacking guards preventing degenerate stall loops:

| Class | Role | Passive / Targeting | Active Ability & Anti-Stacking Guard |
|---|---|---|---|
| **Fighter** | Offense & execution | **+12%** bonus crit chance; **+15%** damage while at `â‰¥ 75%` HP. Prioritizes enemies below `50%` HP before Guardians. | Always takes offensive actions. |
| **Guardian** | Frontline tank | Takes **15% less** incoming damage (`Ã—0.85`). Draws enemy attacks unless a Fighter spots a `< 50%` HP execute target. | **Shield Wall** (4-round cooldown): reduces incoming damage for all living allies by **25%** (`Ã—0.75`) for **2 rounds**. Will not cast if any ally already has an active shield. |
| **Shaman** | Support & sustain | Deals **20% less** basic-attack damage (`Ã—0.80`) as a support trade-off; standard targeting (Guardians first, then first living enemy). | **Healing Aura** (2-round cooldown): heals the most wounded eligible ally below **85% HP** for `10 + Strength + 2 Ã— Level` HP. Healed targets enter a **2-round recovery window** preventing consecutive heals. |
| **Trickster** | Disruption & debuff | Standard targeting when attacking. | **Disruption** (2-round cooldown): targets the highest-threat eligible enemy (`Strength + 2 Ã— Level`) using an Accuracy-vs-Agility roll. On hit, the target **loses its next turn** and is **Blinded (`-20` Accuracy)** for **2 rounds**, then gains **2 full rounds of control immunity**. |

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
  - `attack = 2 Ã— Strength + 2 Ã— Level`
  - `defence = Level + floor(Agility / 12)`
  - `baseDamage = max(1, attack - defence + variation)` with deterministic `variation âˆˆ [-3, +3]`
  - Modifiers then apply in order: Fighter healthy bonus (`Ã—115%`), Shaman attack trade-off (`Ã—80%`), critical hit (`Ã—150%`), Guardian armor (`Ã—85%`), and Shield Wall (`Ã—75%`), floored at `1`.
- **Round limit & tiebreaker:** Battles run for at most **10 rounds**. Eliminating all opposing monsters wins immediately. If both sides still have living monsters after Round 10, the side with the higher remaining total HP percentage wins, evaluated with exact integer arithmetic (`playerRemainingHp Ã— enemyMaxHp â‰¥ enemyRemainingHp Ã— playerMaxHp`; exact ties favor the player).
- **Boss scaling:** Final boss encounters scale opponent stats by **Ã—230% Strength**, **Ã—200% HP**, **+25 Accuracy** (capped at `95`), and **+10 Agility** on top of class-scaled enemy baselines.

### Encounters, XP, leveling & egg drops

Encounters unlock sequentially â€” clearing an encounter permanently marks it `cleared` and unlocks the next one:

| # | Encounter | Opponents | Base XP (Win / Loss) | Egg Drop (on Victory) |
|---:|---|---|---:|---|
| 1 | **Meadow Scouts** | Meadow Pup (Lv 1 Fighter), Field Mouse (Lv 1 Trickster) | 40 / 10 | 20% â€” Fighter or Trickster |
| 2 | **Old Quarry** | Rock Cub (Lv 2 Guardian), Quarry Boar (Lv 2 Fighter) | 50 / 13 | 25% â€” Guardian or Fighter |
| 3 | **Mossy Ruins** | Ruin Wisp (Lv 3 Shaman), Moss Gecko (Lv 3 Trickster), Stone Newt (Lv 3 Guardian) | 60 / 15 | 30% â€” Shaman or Trickster |
| 4 | **Misty Forest** | Fog Wolf (Lv 3 Fighter), Forest Scout (Lv 3 Trickster), Mist Owl (Lv 4 Shaman) | 70 / 18 | 35% â€” Fighter, Guardian, or Shaman |
| 5 | **Frostpeak Summit** *(Final Boss)* | Frost Titan (Lv 10 Guardian, Boss-scaled) | 80 / 20 | **25% â€” exclusive boss-only Frost Titan** |

- **XP & Talent:** Every participating team monster earns `baseXp = 30 + encounterOrder Ã— 10` on victory (`25%` rounded on defeat), multiplied by its Talent: `round(baseXp Ã— Talent / 100)`.
- **Leveling & stat points:** Reaching Level `L + 1` requires `L Ã— 100` XP up to the maximum **Level 10** (where XP resets to `0`). Each level gained grants **+1 pending stat point**, which can be permanently spent on:
  - **+3 Strength**, **+4 Agility**, **+4 Accuracy** (capped at `100`), or **+15 HP**.
- **Egg rewards:** Rolled on victory only. Regular encounters hatch a random non-boss species from the encounter's reward classes; **Frostpeak Summit** exclusively drops the boss-only **Frost Titan** at a 25% chance.

---

## 6. Game Flow

- **Sub-issue:** `#202` Â· **Suggested length:** 1â€“2 pages Â· **Owner:** Benjamin

### Existing repo sources to pull from
- **Step-by-step public API walkthrough (registration â†’ monsters â†’ team â†’ encounter â†’ battle â†’ history):** [docs/api-example.md](api-example.md)
- **Complete external + internal API call table (Arrows 1â€“39):** [docs/requirements/security/THREAT_MODEL.md](requirements/security/THREAT_MODEL.md#detailed-data-flow-review)
- **Executable Bruno collection through Gateway:** [tests/bruno/](../tests/bruno/)

---

## 7. Testing

- **Sub-issue:** `#203` Â· **Suggested length:** 1â€“2 pages Â· **Owner:** Olzhas

### Testing status & evidence *(moved from `README.md`, updated to reflect implemented Bruno & Locust suites)*
- **Unit, component & Testcontainers tests (Maven):**
  - Component and integration-style tests cover all internal backend services, including valid and invalid input and security/ownership cases.
  - PostgreSQL Testcontainers integration tests verify database invariants, pessimistic locking, and concurrent requests across Player (`PlayerConcurrencyIntegrationTest`), Monster (`MonsterIntegrityIntegrationTest`), and Encounter (`EncounterIntegrityIntegrationTest`) Services, alongside deterministic combat balance tests (`BattleBalanceTest`) in Simulator Service.
  - Frontend verification runs ESLint, Vitest (`jsdom` against mock services), and TypeScript/Vite build in `frontend-ci.yml`.
- **Bruno API tests:**
  - See [Bruno testing evidence](testing/bruno-testing-report-notes.md) for local results, coverage, and remaining verification limitations.
  - Collections covering Auth, Player, Monster, and Encounter services with successful and relevant negative-path cases live in [tests/bruno/](../tests/bruno/) with `component.bru` (direct service calls), `gateway.bru` (full backend via Gateway), and Postman v2.1 JSON exports in [tests/bruno/export/](../tests/bruno/export/).
- **End-to-end smoke & infrastructure tests:**
  - [infrastructure/tests/gameplay-smoke.sh](../infrastructure/tests/gameplay-smoke.sh) registers two players, saves a team, verifies cross-player monster rejection, and plays a battle through the HTTPS Gateway; also executed in `infrastructure-ci.yml` alongside TLS, mTLS, PostgreSQL TLS, non-root, and security-header checks.
- **Performance tests (Locust):**
  - Scenario & execution guide: [performance/README.md](../performance/README.md) (`performance/locustfile.py`, `performance/create-accounts.sh`)
  - Latest benchmark results (50 concurrent players, 5736 requests, 0 failures, median 8 ms / p95 33 ms): [docs/performance-report.md](performance-report.md)

---

## 8. Security â€“ Data

- **Sub-issue:** `#204` Â· **Suggested length:** 1â€“2 pages Â· **Owner:** Martin

### Data protection notes *(moved from `README.md`, `backend/README.md`, `infrastructure/README.md`, and `THREAT_MODEL.md`, updated)*
- **Input validation & sanitization:**
  - Strict Bean Validation DTOs with length/range/pattern bounds across services (`RegistrationRequest`, `LoginRequest`, `GrantExperienceRequest`, `BattleRequest`), normalized email handling, Base64URL cookie syntax validation (`RefreshTokenCookieHelper`), ASCII-safe log-injection sanitization in `SecurityAuditLogger`, and PostgreSQL `CHECK` constraints (`V20261212_1200__*`).
  - Centralized `GlobalExceptionHandler` & `SecurityErrorHandler` return sanitized RFC 7807 `ProblemDetail` JSON without internal stack traces or SQL errors.
  - Parameterized Spring Data JPA queries and Flyway-managed schemas prevent SQL injection (`T21`).
- **Sensitive data protected at rest:**
  - `auth-service` (`monster_tamers_auth`): passwords and registration confirmation codes are BCrypt-hashed; refresh tokens are stored as SHA-256 hashes (`auth_refresh_token`); `email` columns in `account` and `registration_attempt` are encrypted at rest with **AES-256-GCM** using domain-separated HMAC-SHA256 synthetic IVs (`EmailEncryptionConverter`, `EmailCryptoService`) keyed by the per-installation `email_encryption_key` Docker secret (verified by `EmailCryptoServiceTest` and `EmailEncryptionIntegrationTest`).
- **Data in transit:**
  - Browser â†” standalone Frontend (`https://localhost:3000`, static SPA) and Browser â†” Gateway (`https://localhost:8080`, direct HTTPS + CORS + `SameSite=Strict`) over HTTPS/TLS 1.2/1.3; internal service-to-service traffic over mandatory Mutual TLS (`server.ssl.client-auth=need`); all four service-to-PostgreSQL connections enforce `ssl=on` and JDBC `sslmode=verify-full&sslrootcert=/run/tls/ca.crt`.
- **Credentials & secrets management:**
  - `tls-init` generates per-installation random Docker secrets under `infrastructure/runtime/` (git-ignored, never committed, verified in `infrastructure-ci.yml`): `tls/tls-password.txt`, `jwt-secret.txt` (48-byte random), `email-encryption-key.txt` (32-byte random), and `db-passwords/{auth,player,monster,encounter}.txt`. Hardcoded fallback secrets/passwords have been removed.
  - **Production deployment note *(moved from `infrastructure/README.md`*):** Local CA, certificates, and secret files are for development only. Production deployments must inject certificates and credentials from a platform secret manager (e.g., Kubernetes Secrets with cert-manager, Azure Key Vault, AWS Secrets Manager/ACM, or HashiCorp Vault) and keep certificate-chain and hostname verification enabled.

---

## 9. Security â€“ Auth. and Authorization

- **Sub-issue:** `#205` Â· **Suggested length:** 1â€“2 pages Â· **Owners:** Benjamin, Martin

### Authentication, sessions & authorization details *(moved from `README.md`, `backend/README.md`, `frontend/README.md`, and `THREAT_MODEL.md`)*
- **OAuth2 / JWT architecture:**
  - Only `auth-service` authenticates user credentials and issues tokens; resource servers (`player`, `monster`, `encounter`, `simulator`) independently validate stateless HS256 JWTs via Spring Security OAuth2 Resource Server (`shared-web` `JwtSecurityAutoConfiguration` / `JwtDecoderFactory`) using the shared per-installation `jwt_secret` Docker secret â€” decentralized validation without per-request calls to `auth-service`.
  - *(Note from old `README.md`)*: Full OAuth2 conformance is not implemented as a separate external authorization server; the system uses `auth-service` as the token issuer with standard JWT bearer authentication and OAuth2 Resource Server validation.
- **JWT access tokens & rotating refresh cookies:**
  - **Access tokens (`AccessTokenIssuer.java`):** Short-lived HS256 JWTs (`JWT_ACCESS_TOKEN_TTL`, default `15m`) containing claims `sub` (account UUID), `iat`, and `exp`. Returned in login/refresh response bodies and kept **only in frontend module memory** (`frontend/src/api/authSession.ts`, never in `localStorage` or `sessionStorage`).
  - **Refresh tokens:** 256-bit opaque tokens stored as SHA-256 hashes in PostgreSQL (`auth_refresh_token`, default `REFRESH_TOKEN_TTL=30d`) and delivered exclusively via an `HttpOnly`, `Secure`, `SameSite=Strict`, `Path=/api/auth` cookie (`POST /api/auth/refresh`, never exposed to frontend JavaScript).
  - **Rotation & replay protection:** Every refresh rotates the token (single-use). Reusing a revoked refresh token triggers replay protection and revokes all active refresh tokens for that account.
  - **Frontend session lifecycle:** On app boot, the frontend performs a silent refresh before rendering protected routes. On `401`, `frontend/src/api/httpClient.ts` deduplicates concurrent refreshes into a single-flight `POST /api/auth/refresh` and retries once. `POST /api/auth/logout` revokes the refresh session server-side (idempotent) and clears the cookie and in-memory token.
- **Service-to-service JWT authentication:**
  - All `/internal/**` endpoints are protected in `shared-web` (`JwtSecurityAutoConfiguration`) by requiring `SCOPE_internal` (`401` if anonymous, `403` if called with a regular user token) and are never routed publicly through the Gateway.
  - Calling services (`auth-service`, `player-service`, `encounter-service`) mint a fresh 60-second HS256 JWT per outgoing internal request via `ServiceTokenIssuer` / `ServiceTokenInterceptor` with `sub` set to `spring.application.name` and `scope=internal`.
- **Per-account authorization & brute-force protection:**
  - Resource servers derive `accountId` exclusively from the verified JWT `sub` claim and enforce ownership on all queries and mutations (cross-account attempts are rejected, tested in unit/integration tests and `gameplay-smoke.sh`).
  - `POST /api/auth/login` limits failed attempts per normalized email using bounded in-memory Bucket4j buckets (`LoginAttemptLimiter`: default `5` attempts, `15m` refill, max `10000` buckets, returning `429 auth.too_many_login_attempts`).

---

## 10. Security â€“ Analyses

- **Sub-issue:** `#206` Â· **Suggested length:** ~1 page Â· **Owner:** Martin

### Configured automated checks & existing scan evidence *(replaces outdated `README.md` claim)*
- **Static code analysis (SAST):** SpotBugs `4.9.3.0` + FindSecBugs `1.14.0` (`effort=Max`, `threshold=High`, `failOnError=true`, `onlyAnalyze=com.monstertamers.-`) in [backend/pom.xml](../backend/pom.xml) and [.github/workflows/backend-ci.yml](../.github/workflows/backend-ci.yml).
- **Dependency & secret scanning:**
  - Backend: Trivy filesystem scan (`scanners: vuln,secret`, `severity: CRITICAL,HIGH`, `ignore-unfixed: true`, `exit-code: 1`) in [.github/workflows/backend-ci.yml](../.github/workflows/backend-ci.yml).
  - Frontend: `npm audit --audit-level=high` and Trivy filesystem scan (`vuln,secret`, `CRITICAL,HIGH`, `ignore-unfixed`) in [.github/workflows/frontend-ci.yml](../.github/workflows/frontend-ci.yml).
- **Container image scanning:**
  - Trivy image scan across all 7 built Docker images (6 backend images from `backend/compose.yaml` + standalone `frontend` image from `frontend/compose.yaml`) with `--severity CRITICAL,HIGH --ignore-unfixed --exit-code 1` in [.github/workflows/infrastructure-ci.yml](../.github/workflows/infrastructure-ci.yml).
  - Base images pinned by SHA-256 digest with `apk upgrade --no-cache` security patching.
  - Historical Trivy scan logs in repo showing progression to **0 fixable CRITICAL/HIGH** across all 7 images:
    - [trivy-results_first.txt](requirements/security/trivy/trivy-results_first.txt)
    - [trivy-results_second.txt](requirements/security/trivy/trivy-results_second.txt)
    - [trivy-results_third.txt](requirements/security/trivy/trivy-results_third.txt)
    - [trivy-results_final.txt](requirements/security/trivy/trivy-results_final.txt)

*(Add final static-analysis summary screenshot and Docker Scout image overview screenshot when compiling the PDF.)*

---

## 11. Security â€“ Threat Model

- **Sub-issue:** `#207` Â· **Suggested length:** 1â€“2 pages Â· **Owner:** Martin

### Existing full source document
The complete threat model is maintained intact in [docs/requirements/security/THREAT_MODEL.md](requirements/security/THREAT_MODEL.md) and already contains:
- Verified system assumptions
- High-level DFD and Detailed API DFD (Arrows 1â€“39)
- Trust Boundaries (`TB1`â€“`TB5`), Assets (`A1`â€“`A18`), and Attack Surfaces (`S1`â€“`S20`)
- STRIDE Walk-the-Diagram matrices and Threat Register (`T1`â€“`T21`)
- Risk Rating, Closed Gaps (`#144`, `#148`, `#149`, `#182`), and Residual-Risk Decisions (`T12`, `T14`, `T18`)

*(Distill into a concise 1â€“2 page chapter with one compact architecture/threat diagram and a focused STRIDE summary table for the final PDF.)*

---

## 12. Use of Generative AI

- **Sub-issue:** `#208` Â· **Suggested length:** ~1 page (~1/3 page per member) Â· **Owners:** Olzhas, Benjamin, Martin

### Existing repo reference
- AI-agent secret-hygiene threat & control (`TB5`, `S20`, `T14`): [docs/requirements/security/THREAT_MODEL.md](requirements/security/THREAT_MODEL.md#risk-rating--decisions-closed-gaps--remaining-partial-rows)

*(Each team member writes their own ~1/3 page section covering tools/agents used, activities, observed advantages & limitations, and verification of correctness/security.)*

---

## 13. Additional Features

- **Sub-issue:** `#209` Â· **Suggested length:** As needed Â· **Owners:** Olzhas, Martin

### Implemented features beyond mandatory red/yellow stories *(collected from READMEs & `THREAT_MODEL.md`)*
- **US-29 â€” Player Profile:** Authenticated profile page backed by `GET /api/players/me` and composed progress `GET /api/players/me/progress`.
- **US-31 â€” Monster Leveling & Stat-Point Allocation:** Talent-scaled battle XP, level progression up to Level 10, persistent stat-point spending (`POST /api/monsters/{monsterId}/stat-points`), and upgrade history.
- **Deterministic Class-Based Combat Engine (`simulator-service`):** Seeded `SplitMix64` PRNG, four tactical class roles with passives/abilities/anti-stacking guards, exact integer HP% Round-10 tiebreaker, and exclusive boss-only Frost Titan egg drop (`25%` on Frostpeak Summit).
- **Defense-in-Depth Security & Resilience Hardening:**
  - Mandatory Mutual TLS (`mTLS`) on all internal services + `SCOPE_internal` short-lived service JWTs
  - PostgreSQL TLS (`ssl=on`, `sslmode=verify-full`) + per-DB Docker secrets
  - AES-256-GCM encryption at rest for player email addresses (`EmailEncryptionConverter`)
  - Rotating `HttpOnly` / `Secure` / `SameSite=Strict` refresh cookies with token-family replay revocation
  - Structured JSON security audit logging (`SecurityAuditLogger`, `GatewayAuditFilter`, `auth-service`) with `X-Correlation-Id` propagation
  - Per-IP Gateway rate limiting (`GatewayRateLimitFilter`) + per-email Bucket4j login throttling (`LoginAttemptLimiter`)
  - Per-service Resilience4j circuit breakers + transactional outbox (`shared-outbox`) for reliable async onboarding
  - Provider-neutral SMTP confirmation-email mode (`MAIL_MODE=smtp`) alongside local `logging` mode
