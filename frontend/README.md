# Monster Tamers frontend

The frontend is a React 19, TypeScript, and Vite application using Tailwind CSS
v4 and the pixel-art assets in `public/assets`.

It supports two API modes configured via environment variables:

- **`http` mode**: Every operation calls the real backend through the API
  Gateway — authentication, player progress, owned monsters, monster species
  catalogue, monster progression and stat-point spending, teams, encounters,
  battles (including egg/XP rewards), and battle history.
- **`mock` mode** (default when no `.env.local` is present): Uses local mock
  services for offline development and automated Vitest tests.

## Environment configuration

Defaults are committed in `.env.example`:

```dotenv
VITE_API_MODE=mock
VITE_GATEWAY_BASE_URL=
VITE_API_BASE_URL=/api
VITE_MOCK_LATENCY_MS=350
```

To run the Vite dev server against the running backend stack, create a local
(git-ignored) `frontend/.env.local`:

```dotenv
VITE_API_MODE=http
VITE_GATEWAY_BASE_URL=
VITE_API_BASE_URL=/api
VITE_MOCK_LATENCY_MS=0
```

Leave `VITE_GATEWAY_BASE_URL` empty so requests use the relative `/api` path.
In development, `vite.config.ts` proxies `/api` to `https://localhost:8080`,
keeping requests same-origin so `SameSite=Strict` refresh cookies work the same
way as in Docker. Restart Vite after changing `.env.local`.

## Development

```bash
npm ci
npm run dev
```

The Vite development server listens on `http://localhost:5173` (`0.0.0.0:5173`).

Available verification checks:

```bash
npm run lint
npm test
npm run build
```

`npm test` runs Vitest in `jsdom` against the local mock services and does not
require the backend to be running.

## Authentication & session handling

In `http` mode, sessions follow a short-lived access token + rotating refresh
cookie model:

- **In-memory access token**: The JWT access token is stored only in module
  memory (`src/api/authSession.ts`), never in `localStorage` or
  `sessionStorage`.
- **Refresh cookie**: Login and refresh set an `HttpOnly`, `Secure`,
  `SameSite=Strict` cookie scoped to `/api/auth`, sent automatically via
  `credentials: "include"`.
- **Startup restore & single-flight `401` retry**: On app boot, the frontend
  attempts a silent refresh before rendering protected routes. If an API call
  receives `401`, `src/api/httpClient.ts` deduplicates concurrent refreshes into
  a single `POST /api/auth/refresh` request and retries the original request
  once.
- **Logout**: Calls `POST /api/auth/logout` to revoke the refresh session
  server-side and clears the in-memory access token.

## Docker & Nginx

The production Docker image (`frontend/Dockerfile`) builds static assets with
Vite and serves them via unprivileged Nginx (`nginxinc/nginx-unprivileged`,
`USER 101`, port `8080`, `frontend/nginx.conf`), exposed by
`backend/compose.yaml` over **HTTPS** at `https://localhost:3000`:

- Serves TLS 1.2/1.3 using its dedicated CA-signed certificate
  (`/run/tls/server.crt`, `/run/tls/server.key`) and sends `Content-Security-Policy`,
  `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and
  `Referrer-Policy: no-referrer` headers on all responses.
- `/api/` is reverse-proxied to `https://gateway-service:8080` with TLS
  verification against `/run/tls/ca.crt`.
- All other routes fall back to `/index.html` so `BrowserRouter` routes (such
  as `/collection`, `/monsters`, `/team`, `/encounters`, `/history`, and
  `/profile`) work on direct navigation and page refresh.
- See [infrastructure/tls/README.md](../infrastructure/tls/README.md) for
  trusting the local development CA in Chrome/Safari/Firefox.

## UI & layout notes

- The sidebar is desktop-persistent and starts closed on mobile. It can be
  closed via the backdrop, `Escape`, or after selecting a navigation item.
- Light/dark theme preference is stored in `localStorage`.

## Data boundaries

- `src/domain/types.ts` — shared domain models
- `src/api/` — HTTP client (`httpClient.ts`), auth API (`auth.ts`), in-memory
  session state (`authSession.ts`), endpoint definitions (`endpoints.ts`), and
  Gateway service adapters (`httpServices.ts`, `createServices.ts`)
- `src/api/mock/` — mock service implementations and fixtures used in `mock`
  mode and Vitest suites

## Assets

See [ATTRIBUTIONS.md](./ATTRIBUTIONS.md) for the pixel-art asset attribution.