# API test collections

Bruno collection with component and integration tests for the Auth, Player, Monster and Encounter services.
Every endpoint has a request with valid input (2xx) and one with invalid input (error response).

- `auth/`, `player/`, `monster/`, `encounter/`: the Bruno requests, one folder per service
- `environments/component.bru`: each service called directly (component tests)
- `environments/gateway.bru`: the same requests through the API gateway (integration tests)
- `export/`: the same collection and environments as Postman v2.1 JSON, importable into Bruno and Postman

## Running

Start the stack with the internal service ports published to the host:

```bash
docker compose -f backend/compose.yaml -f backend/compose.component-tests.yaml up --build -d --wait
```

Run the component tests, then the integration tests:

```bash
tests/bruno/run.sh component
tests/bruno/run.sh gateway
```

`run.sh` needs Node.js, `jq` and Docker. Before the run it creates a fresh confirmed account, plays battles until one
of its monsters earns a stat point, and starts a second registration whose confirmation code the collection submits.
The confirmation codes are read from the auth-service logs. The HTML report is written to `tests/bruno/results/`.

To run the requests from the Bruno or Postman app, import the collection and set the `email`, `password`,
`registrationId` and `confirmationCode` variables by hand.
