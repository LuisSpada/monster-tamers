# Performance report

Load test of the core gameplay through the Gateway with the Locust scenario in
[performance/](../performance/README.md).

## Setup

- Date: 2026-12-08
- Application: the complete Docker Compose stack from `release/v1`, one instance
  per service
- Host: Docker Desktop on an Apple M1 laptop, 8 CPUs and 8 GB available to Docker
- Load: 50 concurrent players, 5 new players per second, 3 minutes

## Results

5736 requests, 0 failures, about 32 requests per second in total.

| Endpoint | Requests | Median, ms | 95th percentile, ms | Max, ms |
|---|---|---|---|---|
| `POST /api/auth/login` | 50 | 130 | 290 | 291 |
| `POST /api/auth/refresh` | 322 | 10 | 21 | 158 |
| `GET /api/monsters` | 1302 | 7 | 16 | 60 |
| `GET /api/monsters/team` | 295 | 6 | 15 | 69 |
| `PUT /api/monsters/team` | 345 | 8 | 26 | 70 |
| `GET /api/encounters` | 1262 | 8 | 17 | 72 |
| `POST /api/encounters/{encounterId}/battles` | 325 | 31 | 58 | 165 |
| `GET /api/encounters/battles` | 565 | 7 | 14 | 49 |
| `GET /api/players/me` | 635 | 7 | 15 | 154 |
| `GET /api/players/me/progress` | 635 | 16 | 30 | 100 |
| **All requests** | **5736** | **8** | **33** | **291** |

## Observations

- No request failed under 50 concurrent players.
- Login is the slowest call because the password hash is checked with BCrypt,
  which is slow by design. It happens once per session.
- A battle is the slowest gameplay call: Encounter loads the team from Monster,
  calls Simulator and saves the result, rewards and progress. Its 95th
  percentile stays below 60 ms.
- `GET /api/players/me/progress` is slower than the other reads because Player
  aggregates data from Monster and Encounter.
