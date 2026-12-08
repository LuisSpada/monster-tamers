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

## Game rules

Monster Tamers is a single-player monster-collecting and auto-battler game.
Players build a team from their collection, challenge a sequence of encounters
of increasing difficulty, earn experience and monster eggs, upgrade their
monsters' stats, and work toward defeating the final boss.

### Encounter rules

- **Starter collection and Talent:** When a new account is initialized, the
  player automatically receives **3 random level-1 starter monsters**. Each
  monster belongs to one of four classes (`Fighter`, `Guardian`, `Shaman`,
  `Trickster`) and rolls a normally distributed **Talent** value between `80`
  and `120` (mean `100`, standard deviation `8`). Talent scales the monster's
  initial base stats (`round(baseStat * talent / 100)`, minimum `1`) and all
  future XP gains.
- **Team composition:** A battle team must contain **1 to 3 unique monsters**
  owned by the authenticated player.
- **Encounter progression:** The game contains 5 ordered encounters. Only the
  first encounter starts `available`; all subsequent encounters remain `locked`
  until the preceding encounter is `cleared`. Already-cleared encounters can be
  replayed at any time.

| Order | Encounter | Opponents (Class, Level) | Egg chance | Reward classes | Final boss |
|---|---|---|---|---|---|
| 1 | Meadow Scouts | Meadow Pup (Fighter, 1), Field Mouse (Trickster, 1) | 20% | Fighter, Trickster | No |
| 2 | Old Quarry | Rock Cub (Guardian, 2), Quarry Boar (Fighter, 2) | 25% | Guardian, Fighter | No |
| 3 | Mossy Ruins | Ruin Wisp (Shaman, 3), Moss Gecko (Trickster, 3), Stone Newt (Guardian, 3) | 30% | Shaman, Trickster | No |
| 4 | Misty Forest | Fog Wolf (Fighter, 3), Forest Scout (Trickster, 3), Mist Owl (Shaman, 4) | 35% | Fighter, Guardian, Shaman | No |
| 5 | Frostpeak Summit | Frost Titan (Guardian, 10) | 0% | — | Yes |

- **Combat resolution:** Battles are resolved server-side as a deterministic
  turn-based auto-battle by the Simulator Service.
  - A deterministic seed is derived from the encounter ID and the ordered list
    of player team monster IDs.
  - Each round, the **player's team acts first**, followed by the **enemy
    team** (if any enemies remain undefeated).
  - Living combatants act in order and always attack the **first undefeated
    opposing combatant**.
  - **Damage formula:**
    `damage = max(1, attack - defence + variation)`, where:
    - `attack = strength + 2 * level`
    - `defence = level + floor(agility / 10)`
    - `variation` is a deterministic integer in `[-3, +3]` derived from the
      battle seed, round, attacker index and attacker ID.
  - Enemy combat stats are derived from their level:
    `strength = 8 + 3 * level`, `hp = 60 + 20 * level`,
    `accuracy = min(100, 55 + 3 * level)`, `agility = 25 + 4 * level`.

### Lifecycle

1. **Account setup:** Register an account, confirm registration, and log in.
   Account creation automatically initializes the player profile and starter
   collection.
2. **Preparation:** Browse the monster collection and species catalogue, inspect
   stats, spend any pending stat points, and save a valid team of 1 to 3
   monsters.
3. **Encounter execution:** Select an `available` or `cleared` encounter and
   start the battle. Battles resolve synchronously in a single server-side
   request (there is no mid-battle turn input or escape action):
   1. Encounter Service validates the team (`1..3` unique monster IDs) and
      verifies that the encounter exists and is not `locked`.
   2. Encounter Service fetches the player's monsters from Monster Service and
      verifies ownership and integrity.
   3. Encounter Service sends the team and encounter opponents to Simulator
      Service and validates the returned battle result.
   4. Encounter Service grants post-battle rewards (XP and, on victory, a
      possible egg) through Monster Service.
   5. Encounter Service persists the battle summary, round-by-round event log
      and rewards to battle history.
   6. On victory, Encounter Service marks the encounter `cleared` and unlocks
      the next encounter in order.
4. **Progression & replay:** Inspect the battle result and history, allocate
   earned stat points to strengthen monsters, and challenge the next unlocked
   encounter (or replay earlier ones to farm XP and eggs).

### Outcomes

- **Victory:**
  - The encounter is marked `cleared` and the next encounter becomes
    `available` (replaying an already-cleared encounter leaves progress
    unchanged).
  - Every participating team monster receives base XP of
    `30 + 10 * encounterOrder`, scaled by its Talent
    (`round(baseXp * talent / 100)`).
  - An egg drop is rolled against the encounter's `eggChance` (`0..100`). If
    successful, a random species from the encounter's reward classes is hatched
    at level 1 with a freshly rolled Talent and added to the player's
    collection.
- **Defeat:**
  - Encounter progression does not advance.
  - Every participating team monster still receives reduced base XP equal to
    `25%` of the victory base XP (rounded), scaled by its Talent.
  - No egg reward is granted.
- **Level-ups and stat upgrades:**
  - Reaching `level * 100` XP levels a monster up and carries over any
    remaining XP (multiple level-ups from a single battle are supported).
  - Each level gained awards **1 pending stat point**.
  - Spending a stat point permanently increases the chosen stat (`+5` for `HP`;
    `+1` for `Strength`, `Accuracy` or `Agility`) and records an entry in the
    monster's upgrade history.

### Termination conditions

- **Battle termination:** A battle ends as soon as one of the following occurs:
  1. All enemy combatants reach `0 HP` → **Victory**.
  2. All player combatants reach `0 HP` → **Defeat**.
  3. **Maximum round limit (`10` rounds) reached:** If combatants remain active
     on both sides after round 10, the battle terminates and compares total
     remaining HP across each side. If `playerRemainingHp >= enemyRemainingHp`,
     the outcome is **Victory** (ties favor the player); otherwise **Defeat**.
- **Progression termination:**
  - Individual monsters stop gaining XP once they reach the **level cap
    (`level 10`)**; XP at max level is ignored.
  - Defeating encounter 5 (**Frostpeak Summit**, `isFinalBoss = true`) completes
    the campaign journey; no further encounters unlock, though all encounters
    remain replayable.

### Handling of contingencies

Contingencies cover invalid inputs, edge cases, concurrency, service failures
and tampering attempts outside the normal gameplay flow:

- **Invalid or disallowed gameplay requests:**
  - Teams with fewer than 1 or more than 3 monsters, null IDs, or duplicate
    monsters are rejected with `422` (`battle.team_invalid` /
    `team.duplicate_monster`).
  - Attempting to use a monster not owned by the authenticated player is
    rejected (`422 team.monster_not_owned` when saving a team;
    `502 battle.monsters_unavailable` when starting a battle).
  - Requesting a nonexistent encounter or battle returns `404`
    (`encounter.not_found` / `battle.not_found`).
  - Starting a `locked` encounter is rejected with `409` (`encounter.locked`).
  - Attempting to spend a stat point when a monster has `0` pending points is
    rejected with `409` (`monster.no_stat_points`).
- **Concurrency and idempotency:**
  - Spending stat points and granting post-battle XP acquire row-level database
    locks on the affected monsters so concurrent requests cannot double-spend
    points or lose XP updates.
  - Starter-collection initialization is idempotent: if an account already owns
    monsters, duplicate initialization calls are ignored.
  - Replaying an already-cleared encounter does not reset or duplicate
    unlocks.
- **Downstream service and partial failures:**
  - If Monster Service is unreachable when loading the battle team or granting
    XP, the battle request fails with `502` (`battle.monsters_unavailable`) and
    the transaction rolls back so no inconsistent battle record is persisted.
  - If Simulator Service is unreachable (`503 battle.simulator_unavailable`) or
    returns a malformed payload (`502 battle.simulator_response_invalid`), the
    battle is aborted cleanly without altering player progress.
  - **Graceful egg-reward degradation:** If an egg drop is triggered on victory
    but Monster Service fails to hatch the monster, the failure is logged and
    the battle still completes with `egg = null` rather than discarding the
    player's victory and XP.
- **Security and integrity:**
  - Battle outcomes, XP, egg drops and unlocks are computed exclusively on the
    backend; client-submitted outcomes are never accepted.
  - All player data is scoped to the authenticated JWT identity, internal
    endpoints require short-lived service JWTs, and login attempts are
    rate-limited (`429`). Further threat-model controls and mitigations are
    tracked in [docs/requirements/THREAT_MODEL.md](docs/requirements/THREAT_MODEL.md).

## Architecture

The following diagram shows the implemented microservice architecture,
including direct internal service calls and service-owned databases.

![Planned Monster Tamers microservice architecture](docs/architecture/architecture.svg)

Only the Gateway is exposed publicly by the backend Docker Compose stack.
Internal services communicate directly over the private Docker network;
their APIs and databases are not exposed publicly.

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
  initializes an account's collection after player creation; the frontend can
  load the collection through the Gateway.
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
  Encounter orchestration and the Simulator Service calculate victory or
  defeat, rounds and battle events.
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
  Partially implemented.** Service-owned PostgreSQL persistence, ownership
  checks, service-to-service JWT authentication on `/internal/**`, validation,
  input/error handling and persisted battle-history lookup are present, as are
  persisted XP, level-ups, stat upgrades and the player-progress summary.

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
- Services expose REST endpoints, communicate over HTTPS in the Compose
  environment and keep service-owned persistent state.
- The Gateway is the public backend entry point. The frontend is configured to
  call the Gateway rather than internal services or databases.
- The repository contains a README with installation, build, run and testing
  instructions.
- The frontend container is part of the Compose stack and proxies `/api` to
  the Gateway, so the complete architecture is started by one Compose command.
- Docker images run as the non-root `app` user, and the local TLS generation
  flow creates certificates for every service.

**Still missing or incomplete**

- In HTTP mode the frontend uses the backend for every operation; the mock
  services remain only for local development and tests.
- Some business logic still exists in the frontend mock service for local
  simulation. The final client should delegate all authoritative rules and
  state changes to backend services.
- The frontend currently uses HTTP for its local Vite development address;
  HTTPS is used for backend service communication.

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
- Backend Maven verification and frontend lint, test and build commands run in
  GitHub Actions.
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

The generated certificates, private keys, keystores and password file are
stored under:

```text
infrastructure/runtime/tls/
```

This directory is ignored by Git and must never be committed.

#### If certificates already exist and must be replaced:

Delete `infrastructure/runtime/tls/` and run the command again.

The first start builds all images and may take several minutes.

### 3. Open the application

```text
http://localhost:3000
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

1. Open `http://localhost:3000`.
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
| Frontend | `http://localhost:3000` |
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
.\mvnw.cmd clean verify
```

for mac/Linux:
```powershell
cd backend
./mvnw clean verify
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
