import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setAccessToken } from "./authSession";
import { createHybridServices } from "./hybridServices";

const baseUrl = "http://localhost:8080";
const monsterId = "44ed4dd1-6abd-4991-97cc-86bf95429a10";
const encounterId = "00000000-0000-0000-0000-000000000005";

const backendMonster = {
  id: monsterId,
  name: "Backend Fox",
  monsterClass: "Fighter" as const,
  avatarVariant: 0,
  obtainedAt: "2026-11-13T10:00:00Z",
  talent: 100,
  skill: { name: "Quick Strike", description: "A fast attack." },
  trait: { name: "Steady", description: "Keeps calm." },
  level: 2,
  xp: 10,
  xpToNext: 200,
  pendingPoints: 0,
  stats: { strength: 11, hp: 100, accuracy: 60, agility: 40 },
  upgrades: [
    {
      id: "u-1",
      stat: "strength" as const,
      newValue: 11,
      levelAtUpgrade: 2,
      at: "2026-11-28T10:00:00Z",
    },
  ],
};

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

beforeEach(() => {
  sessionStorage.clear();
  vi.restoreAllMocks();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("hybrid services: monster progression via backend", () => {
  it("loads a single monster from the backend", async () => {
    setAccessToken("detail-token");
    const fetchMock = vi.fn().mockResolvedValue(json(backendMonster));
    vi.stubGlobal("fetch", fetchMock);

    const services = createHybridServices(baseUrl, { latencyMs: 0 });
    const monster = await services.monsters.getMonster(monsterId);

    expect(fetchMock).toHaveBeenCalledWith(
      `${baseUrl}/api/monsters/${monsterId}`,
      expect.objectContaining({
        method: "GET",
        headers: expect.objectContaining({ Authorization: "Bearer detail-token" }),
      }),
    );
    expect(monster).toEqual(backendMonster);
  });

  it("spends a stat point through the backend", async () => {
    setAccessToken("spend-token");
    const fetchMock = vi.fn().mockResolvedValue(json(backendMonster));
    vi.stubGlobal("fetch", fetchMock);

    const services = createHybridServices(baseUrl, { latencyMs: 0 });
    const monster = await services.monsters.spendStatPoint(monsterId, "strength");

    expect(fetchMock).toHaveBeenCalledWith(
      `${baseUrl}/api/monsters/${monsterId}/stat-points`,
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ stat: "strength" }),
        headers: expect.objectContaining({
          "Content-Type": "application/json",
          Authorization: "Bearer spend-token",
        }),
      }),
    );
    expect(monster.upgrades).toHaveLength(1);
  });

  it("surfaces the backend error when there are no stat points", async () => {
    setAccessToken("spend-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        json(
          { status: 409, code: "monster.no_stat_points", detail: "This monster has no unspent stat points" },
          409,
        ),
      ),
    );

    const services = createHybridServices(baseUrl, { latencyMs: 0 });

    await expect(services.monsters.spendStatPoint(monsterId, "hp")).rejects.toMatchObject({
      status: 409,
      code: "monster.no_stat_points",
    });
  });

  it("maps XP awards and level-ups from the battle result", async () => {
    setAccessToken("battle-token");
    const fetchMock = vi.fn().mockResolvedValue(
      json({
        id: "30000000-0000-0000-0000-000000000009",
        encounterId,
        encounterName: "Frostpeak Summit",
        finalBoss: true,
        playedAt: "2026-11-28T12:00:00Z",
        outcome: "victory",
        rounds: 4,
        participants: [{ monsterId, name: "Backend Fox", monsterClass: "Fighter", level: 1 }],
        rewards: {
          egg: null,
          xp: [{ monsterId, name: "Backend Fox", xpGained: 60 }],
          levelUps: [{ monsterId, name: "Backend Fox", fromLevel: 1, toLevel: 2, pointsGained: 1 }],
        },
        events: [],
      }),
    );
    vi.stubGlobal("fetch", fetchMock);

    const services = createHybridServices(baseUrl, { latencyMs: 0 });
    const result = await services.battles.startBattle(encounterId, [monsterId]);

    expect(result.rewards.xp).toEqual([{ monsterId, name: "Backend Fox", xpGained: 60 }]);
    expect(result.rewards.levelUps).toEqual([
      { monsterId, name: "Backend Fox", fromLevel: 1, toLevel: 2, pointsGained: 1 },
    ]);
    expect(result.rewards.finalBossDefeated).toBe(true);
  });

  it("loads the player progress from the backend", async () => {
    setAccessToken("progress-token");
    const progress = {
      playerName: "Tamer-1234",
      collectionSize: 8,
      teamSize: 3,
      encountersCleared: 3,
      encountersTotal: 5,
      pendingPoints: 2,
      finalBossDefeated: false,
      wins: 7,
      losses: 2,
    };
    const fetchMock = vi.fn().mockResolvedValue(json(progress));
    vi.stubGlobal("fetch", fetchMock);

    const services = createHybridServices(baseUrl, { latencyMs: 0 });
    const result = await services.players.getProgress();

    expect(fetchMock).toHaveBeenCalledWith(
      `${baseUrl}/api/players/me/progress`,
      expect.objectContaining({
        method: "GET",
        headers: expect.objectContaining({ Authorization: "Bearer progress-token" }),
      }),
    );
    expect(result).toEqual(progress);
  });

  it("surfaces a backend error while loading the player progress", async () => {
    setAccessToken("progress-token");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        json({ status: 502, code: "player.progress_unavailable", detail: "Player progress could not be loaded" }, 502),
      ),
    );

    const services = createHybridServices(baseUrl, { latencyMs: 0 });

    await expect(services.players.getProgress()).rejects.toMatchObject({
      status: 502,
      code: "player.progress_unavailable",
    });
  });
});
