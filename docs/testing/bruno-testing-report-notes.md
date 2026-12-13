# Bruno API Testing: Implementation and Evidence

## Purpose and scope

Bruno tests support issues **#58** (full-backend integration smoke tests) and **#143** (verification of acceptance criteria, game rules, ownership, outcomes, and persistence). They exercise the real HTTPS backend rather than frontend mock data.

## Test organization

- **Component run:** exercises Auth, Player, Monster, and Encounter APIs, plus selected internal Player endpoints using mTLS and a service JWT.
- **Gateway run:** exercises public APIs through the HTTPS Gateway with real registration, confirmation, login, and bearer-token authorization.
- Collections are stored in `tests/bruno/`, with environments in `tests/bruno/environments/`, a runner at `tests/bruno/run.sh`, and a Postman-compatible export in `tests/bruno/export/`.
- Existing `MAIL_MODE=logging` is used to obtain disposable registration confirmation codes; external Brevo credentials are not required.

## Verification coverage

Tests check successful and rejected requests, response bodies, JWT failures, invalid team sizes and duplicate IDs, foreign-account access, locked encounters, battle results, rewards, history, and persisted monster/team/player progress. The gameplay suite checks state before and after a battle and after logging in again. The component run additionally tests selected internal endpoints with client certificates and a service token.

## Observed local results (12 December 2026)

| Run | Requests | Tests | Result |
|---|---:|---:|---|
| Component | 83/83 | 169/169 | PASS |
| Gateway integration | 77/77 | 158/158 | PASS |
| **Total** | **160/160** | **327/327** | **PASS** |

Both runs used a locally running Docker Compose stack with all 11 containers healthy. Gateway health returned `UP` over HTTPS. HTML reports were written to `tests/bruno/results/component.html` and `tests/bruno/results/gateway.html`.

## Reproduction (summary)

From the repository root, initialize local TLS/secrets and start the Compose stack using the project README. The component overlay publishes internal service ports for testing only. With Git Bash, Docker, Node/npm, curl, OpenSSL, and jq available, run:

```powershell
$env:GATEWAY_RATE_LIMIT_CAPACITY = "2000"
docker compose -f backend/compose.yaml -f backend/compose.component-tests.yaml up -d --wait --wait-timeout 300
& "C:\Program Files\Git\bin\bash.exe" tests/bruno/run.sh component
& "C:\Program Files\Git\bin\bash.exe" tests/bruno/run.sh gateway
```

The runner pins `@usebruno/cli@2.15.1`. On Windows, local CA revocation checking required curl's `--ssl-revoke-best-effort` when using Schannel; CA validation remained enabled.

## CI and remaining verification

`infrastructure-ci.yml` has been modified to run both Bruno suites, upload HTML reports, and include Bruno paths in workflow triggers. **A successful GitHub Actions run has not yet been demonstrated**; local passing tests do not prove CI success. The course also requires valid and invalid-input coverage for *every endpoint* of at least three isolated internal services. The observed component suite includes substantial coverage, but a final endpoint-by-endpoint comparison with OpenAPI is still needed before claiming full compliance.

## Report integration

Summarize this evidence in the final report's **Testing** section. Keep operational commands and full Bruno collections in the repository; include only representative test cases, coverage rationale, and observed outcomes in the report.

## Endpoint coverage interpretation (#229)

The public Auth, Player, Monster and Encounter operations have success and negative-path tests.
Some GET operations have no user-controlled body or query input; their negative cases exercise
authentication, invalid IDs, or account isolation. Logout is idempotent without a cookie, so
its existing wrong-method test does not establish invalid-input coverage for the POST operation.
Internal endpoint coverage is selective, not exhaustive. Runtime OpenAPI snapshots were compared
for documentation synchronization; final CI execution must still be confirmed independently.
