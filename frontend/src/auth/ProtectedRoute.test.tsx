import {
  cleanup,
  render,
  screen,
} from "@testing-library/react";
import {
  MemoryRouter,
  Route,
  Routes,
  useLocation,
} from "react-router-dom";
import {
  afterEach,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from "vitest";
import {
  clearAccessToken,
  getAccessToken,
  setAccessToken,
} from "@/api/authSession";
import { AuthProvider } from "./AuthProvider";
import {
  ProtectedRoute,
  type LoginNavigationState,
} from "./ProtectedRoute";

function LoginProbe() {
  const location = useLocation();

  const state =
    location.state as LoginNavigationState | null;

  return (
    <>
      <div data-testid="location">
        {location.pathname}
      </div>

      <div data-testid="return-to">
        {state?.returnTo ?? ""}
      </div>
    </>
  );
}

function renderProtectedRoute(
  initialRoute = "/collection",
) {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <AuthProvider>
        <Routes>
          <Route
            path="/login"
            element={<LoginProbe />}
          />

          <Route element={<ProtectedRoute />}>
            <Route
              path="/collection"
              element={
                <div>Protected collection</div>
              }
            />
          </Route>
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  sessionStorage.clear();
  vi.restoreAllMocks();
});

afterEach(() => {
  vi.unstubAllGlobals();
  clearAccessToken();
  cleanup();
});

describe("ProtectedRoute", () => {
  it("redirects unauthenticated users to login after startup refresh fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(new Response(null, { status: 401 })),
    );

    renderProtectedRoute();

    expect(
      await screen.findByTestId("location"),
    ).toHaveTextContent("/login");
  });

  it("preserves the complete requested route", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(new Response(null, { status: 401 })),
    );

    renderProtectedRoute(
      "/collection?class=Fighter#owned",
    );

    expect(
      await screen.findByTestId("return-to"),
    ).toHaveTextContent(
      "/collection?class=Fighter#owned",
    );
  });

  it("restores a session on startup when refresh succeeds", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(
          JSON.stringify({ accessToken: "restored-session-token" }),
          {
            status: 200,
            headers: { "Content-Type": "application/json" },
          },
        ),
      ),
    );

    renderProtectedRoute();

    expect(
      await screen.findByText("Protected collection"),
    ).toBeInTheDocument();
    expect(getAccessToken()).toBe("restored-session-token");
    expect(sessionStorage.length).toBe(0);
  });

  it("renders protected content with an existing token", () => {
    setAccessToken("existing-session-token");

    renderProtectedRoute();

    expect(
      screen.getByText("Protected collection"),
    ).toBeInTheDocument();
  });
});