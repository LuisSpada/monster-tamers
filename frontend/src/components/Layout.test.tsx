import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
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
  getAccessToken,
  setAccessToken,
} from "@/api/authSession";
import { ServicesProvider } from "@/api/ServicesProvider";
import { AuthProvider } from "@/auth/AuthProvider";
import {
  createTestServices,
} from "@/test/gameTestUtils";
import Layout from "./Layout";

function LocationProbe() {
  const location = useLocation();

  return (
    <div data-testid="location">
      {location.pathname}
    </div>
  );
}

function renderLayout() {
  const services = createTestServices();

  return render(
    <MemoryRouter initialEntries={["/"]}>
      <AuthProvider>
        <ServicesProvider services={services}>
          <Routes>
            <Route
              path="/login"
              element={<LocationProbe />}
            />

            <Route element={<Layout />}>
              <Route
                index
                element={<div>Home content</div>}
              />
            </Route>
          </Routes>
        </ServicesProvider>
      </AuthProvider>
    </MemoryRouter>,
  );
}

let fetchMock: ReturnType<typeof vi.fn>;

beforeEach(() => {
  sessionStorage.clear();
  setAccessToken("test-access-token");
  fetchMock = vi.fn().mockResolvedValue(
    new Response(null, { status: 204 }),
  );
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  sessionStorage.clear();
});

describe("Layout", () => {
  it("starts with a closed mobile sidebar and exposes an accessible toggle", () => {
    renderLayout();

    expect(
      screen.getByRole("button", {
        name: "Open sidebar",
      }),
    ).toHaveAttribute(
      "aria-expanded",
      "false",
    );

    expect(
      screen.getByRole("navigation"),
    ).toBeInTheDocument();
  });

  it("opens and closes the sidebar from the header toggle", () => {
    renderLayout();

    const openButton = screen.getByRole(
      "button",
      {
        name: "Open sidebar",
      },
    );

    fireEvent.click(openButton);

    const closeButton = screen.getByRole(
      "button",
      {
        name: "Close sidebar",
        expanded: true,
      },
    );

    expect(closeButton).toHaveAttribute(
      "aria-expanded",
      "true",
    );

    fireEvent.click(closeButton);

    expect(
      screen.getByRole("button", {
        name: "Open sidebar",
      }),
    ).toHaveAttribute(
      "aria-expanded",
      "false",
    );
  });

  it("logs out from the sidebar and navigates to login", async () => {
    renderLayout();

    fireEvent.click(
      screen.getByRole("button", {
        name: "Open sidebar",
      }),
    );

    fireEvent.click(
      screen.getByRole("button", {
        name: "Log out",
      }),
    );

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/auth/logout",
      expect.objectContaining({
        method: "POST",
        credentials: "include",
      }),
    );

    await waitFor(() => {
      expect(getAccessToken()).toBeNull();
    });

    expect(
      screen.getByTestId("location"),
    ).toHaveTextContent("/login");
  });

  it("logs out from the user menu and navigates to login", async () => {
    renderLayout();

    fireEvent.click(
      screen.getByRole("button", {
        name: "User menu",
      }),
    );

    fireEvent.click(
      screen.getByRole("menuitem", {
        name: "Log out",
      }),
    );

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/auth/logout",
      expect.objectContaining({
        method: "POST",
        credentials: "include",
      }),
    );

    await waitFor(() => {
      expect(getAccessToken()).toBeNull();
    });

    expect(
      screen.getByTestId("location"),
    ).toHaveTextContent("/login");
  });
});