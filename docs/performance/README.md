# Performance tests

Load tests use [Locust](https://locust.io) and call only the public Gateway.
Locust runs in Docker on the Compose `backend` network, so neither Python nor
Locust has to be installed locally.

## Scenario

Every virtual player logs in once with its own account, waits for its starter
monsters and saves a team. Then it repeatedly picks a weighted task and waits
1–3 seconds between tasks:

| Task | Weight | Requests |
|---|---|---|
| View collection | 4 | `GET /api/monsters` |
| View encounters | 3 | `GET /api/encounters` |
| View history | 2 | `GET /api/encounters/battles` |
| View profile | 2 | `GET /api/players/me`, `GET /api/players/me/progress` |
| Edit team | 1 | `GET /api/monsters/team`, `PUT /api/monsters/team` |
| Play battle | 1 | `GET /api/encounters`, `POST /api/encounters/{encounterId}/battles` |
| Refresh session | 1 | `POST /api/auth/refresh` |

Registration is not part of the load: the confirmation code is only written to
the Auth Service log, so accounts are created before the run.

## Run

From the repository root, with the application started as described in the
root [README.md](../../README.md#get-started):

> **Note (Gateway rate limiting):** `gateway-service` enforces a per-IP rate
> limit (`120 req/min` by default). Because `create-accounts.sh` and Locust send
> high request volumes from a single IP, temporarily disable (or raise) the
> Gateway rate limit before running load tests:
>
> ```bash
> GATEWAY_RATE_LIMIT_ENABLED=false docker compose -f backend/compose.yaml up -d gateway-service
> ```
>
> Re-enable it afterward with `docker compose -f backend/compose.yaml up -d gateway-service`.

1. Create the test accounts (bash, curl and jq; on Windows use Git Bash or WSL):

```bash
./tests/performance/create-accounts.sh 50
```

2. Run Locust (50 users, 5 new users per second, 3 minutes):

```bash
docker compose -f backend/compose.yaml --profile performance run --rm locust
```

The load can be changed with `LOCUST_USERS`, `LOCUST_SPAWN_RATE` and
`LOCUST_RUN_TIME`, for example:

```bash
LOCUST_USERS=100 LOCUST_RUN_TIME=5m docker compose -f backend/compose.yaml --profile performance run --rm locust
```

Results are written to `tests/performance/results/`: `report.html` and CSV files with
statistics per endpoint. Both `accounts.csv` and `results/` are ignored by Git.

## Expected Outcome

Under the default 50-user / 3-minute workload, all requests should complete with
`0%` failures (see the recorded baseline in
[docs/performance-report.md](../../docs/performance-report.md)).
