import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { clearAccessToken, getAccessToken, setAccessToken } from "./authSession";
import { createHttpServices } from "./httpServices";

const baseUrl = "http://localhost:8080";
const monsterId = "44ed4dd1-6abd-4991-97cc-86bf95429a10";

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

beforeEach(() => {
  sessionStorage.clear();
  vi.restoreAllMocks();
});

afterEach(() => {
  vi.unstubAllGlobals();
  clearAccessToken();
});

describe("monster HTTP services", () => {
  it("sends the bearer token when loading the collection and accepts an empty collection", async () => {
    setAccessToken("collection-token");
    const fetchMock = vi.fn().mockResolvedValue(json([]));
    vi.stubGlobal("fetch", fetchMock);

    const monsters = await createHttpServices(baseUrl).monsters.listMonsters();

    expect(monsters).toEqual([]);
    expect(fetchMock).toHaveBeenCalledWith(
      `${baseUrl}/api/monsters`,
      expect.objectContaining({
        method: "GET",
        headers: expect.objectContaining({ Authorization: "Bearer collection-token" }),
      }),
    );
  });

  it("sends the bearer token when loading one monster", async () => {
    setAccessToken("detail-token");
    const fetchMock = vi.fn().mockResolvedValue(json({ id: monsterId, name: "Backend Fox" }));
    vi.stubGlobal("fetch", fetchMock);

    const monster = await createHttpServices(baseUrl).monsters.getMonster(monsterId);

    expect(monster.name).toBe("Backend Fox");
    expect(fetchMock).toHaveBeenCalledWith(
      `${baseUrl}/api/monsters/${monsterId}`,
      expect.objectContaining({ headers: expect.objectContaining({ Authorization: "Bearer detail-token" }) }),
    );
  });

  it("maps an unknown monster to a 404 ApiError with the backend code", async () => {
    setAccessToken("detail-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(json({ status: 404, code: "monster.not_found", detail: "Monster not found" }, 404)),
    );

    await expect(createHttpServices(baseUrl).monsters.getMonster(monsterId)).rejects.toMatchObject({
      status: 404,
      code: "monster.not_found",
      message: "Monster not found",
    });
  });

  it("maps an expired session to a 401 ApiError and forgets the stored token", async () => {
    setAccessToken("expired-token");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json({ status: 401, code: "auth.unauthorized" }, 401)));

    await expect(createHttpServices(baseUrl).monsters.listMonsters()).rejects.toMatchObject({ status: 401 });
    expect(getAccessToken()).toBeNull();
  });

  it("maps a network failure to a NETWORK_ERROR ApiError", async () => {
    setAccessToken("token");
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));

    await expect(createHttpServices(baseUrl).monsters.getMonster(monsterId)).rejects.toMatchObject({
      status: 0,
      code: "NETWORK_ERROR",
    });
  });
});
