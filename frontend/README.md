# Frontend

The Monster Tamers frontend is a **React `19.3`**, **TypeScript `5.9`**, and
**Vite `8.3`** single-page application styled with **Tailwind CSS `4.3`** and
tested with **Vitest `5.0`** (Node.js **24**).

- For starting the complete Docker stack (`https://localhost:3000`), see the
  root [README.md](../README.md).
- For trusting the local development CA in your browser, see
  [infrastructure/tls/README.md](../infrastructure/tls/README.md#trusting-the-local-ca-in-browsers-and-os-stores).

---

## API Modes & Environment Configuration

Defaults are committed in `frontend/.env.example`:

```dotenv
VITE_API_MODE=mock
VITE_GATEWAY_BASE_URL=
VITE_API_BASE_URL=/api
VITE_MOCK_LATENCY_MS=350
```

- **`http` mode (used by the Docker build):** Every operation calls the real
  backend through the API Gateway (authentication, player progress, owned
  monsters, species catalogue, stat-point spending, teams, encounters, battles,
  and battle history).
- **`mock` mode (default when no `.env.local` exists):** Uses local mock
  services in `src/api/mock/` for offline UI development and Vitest tests.

### Connect Vite Dev Server to the Running Backend

Create a git-ignored `frontend/.env.local`:

```dotenv
VITE_API_MODE=http
VITE_GATEWAY_BASE_URL=
VITE_API_BASE_URL=/api
VITE_MOCK_LATENCY_MS=0
```

Leave `VITE_GATEWAY_BASE_URL` empty so browser requests use the relative `/api`
path. `vite.config.ts` proxies `/api` to `https://localhost:8080`, keeping
requests same-origin so `SameSite=Strict` refresh cookies work identically to
Docker. Restart Vite after editing `.env.local`.

---

## Development

Requires **Node.js 24**. From `frontend/`:

```bash
npm ci
npm run dev
```

The Vite dev server listens on `http://localhost:5173`.

### Verification Checks

```bash
cd frontend
npm run lint
npm test
npm run build
npm audit --audit-level=high
```

`npm test` runs Vitest in `jsdom` against the local mock services and does not
require the backend stack to be running.

---

## Docker & Nginx Container

`frontend/Dockerfile` builds static assets in `node:24-alpine` (`VITE_API_MODE=http`)
and serves them via a SHA-pinned unprivileged Nginx image
(`nginxinc/nginx-unprivileged:alpine-slim`, `USER 101`, port `8080`,
`frontend/nginx.conf`), exposed by `backend/compose.yaml` at
`https://localhost:3000`:

- Serves TLS 1.2/1.3 using `/run/tls/server.crt` and `/run/tls/server.key`.
- Adds `Content-Security-Policy`, `X-Content-Type-Options: nosniff`,
  `X-Frame-Options: DENY`, and `Referrer-Policy: no-referrer` on all responses.
- Reverse-proxies `/api/` to `https://gateway-service:8080` while verifying
  `/run/tls/ca.crt`.
- Falls back non-API paths to `/index.html` for `BrowserRouter` SPA routes
  (`/collection`, `/monsters`, `/team`, `/encounters`, `/history`, `/profile`).

---

## Session & Code Structure Notes

- **Session handling (`http` mode):** Access tokens are stored only in JS module
  memory (`src/api/authSession.ts`), paired with an `HttpOnly` / `Secure` /
  `SameSite=Strict` refresh cookie (`/api/auth`), silent startup session
  restore, and single-flight `401` refresh-and-retry in `src/api/httpClient.ts`.
  See [docs/report-draft.md](../docs/report-draft.md#9-security--auth-and-authorization)
  for the full auth/session design.
- **UI & storage:** The sidebar is desktop-persistent and collapsible on mobile
  (backdrop, `Escape`, or navigation click). Only the light/dark theme
  preference is persisted in `localStorage`.
- **Key directories:**
  - `src/domain/types.ts` — shared domain models
  - `src/api/` — HTTP client, auth API, in-memory session state, endpoint
    definitions, and Gateway service adapters
  - `src/api/mock/` — mock services and fixtures for `mock` mode and Vitest
- **Assets:** Pixel-art attributions live in [ATTRIBUTIONS.md](./ATTRIBUTIONS.md).
