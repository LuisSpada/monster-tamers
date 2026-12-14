# Performance report

Load test of the core gameplay through the Gateway with the Locust scenario in
[tests/performance/](../tests/performance/README.md).

## Setup

- Date: 2026-12-13
- Application: the complete hardened Docker Compose stack (HTTPS edge, internal
  mTLS, PostgreSQL TLS `verify-full`, AES-256-GCM email encryption), one
  instance per service
- Host: Docker Desktop on macOS (Apple Silicon)
- Load: 50 concurrent players, 5 new players per second, 3 minutes

## Results

5765 requests, 0 failures, about 32.1 requests per second in total.

| Endpoint | Requests | Median, ms | 95th percentile, ms | Max, ms |
|---|---|---|---|---|
| `POST /api/auth/login` | 50 | 86 | 150 | 155 |
| `POST /api/auth/refresh` | 321 | 7 | 14 | 35 |
| `GET /api/monsters` | 1317 | 5 | 11 | 71 |
| `GET /api/monsters/team` | 313 | 4 | 8 | 12 |
| `PUT /api/monsters/team` | 363 | 6 | 14 | 83 |
| `GET /api/encounters` | 1234 | 5 | 11 | 274 |
| `POST /api/encounters/{encounterId}/battles` | 286 | 21 | 36 | 324 |
| `GET /api/encounters/battles` | 621 | 5 | 11 | 252 |
| `GET /api/players/me` | 630 | 5 | 11 | 43 |
| `GET /api/players/me/progress` | 630 | 11 | 20 | 238 |
| **All requests** | **5765** | **6** | **19** | **324** |

## Observations

- No request failed under 50 concurrent players (0% error rate).
- Login is the slowest call because the password hash is checked with BCrypt,
  which is slow by design. It happens once per session.
- A battle is the slowest gameplay call: Encounter loads the team from Monster,
  calls Simulator and saves the result, rewards and progress. Its 95th
  percentile stays below 40 ms (36 ms).
- `GET /api/players/me/progress` is slower than the other reads because Player
  aggregates data from Monster and Encounter.