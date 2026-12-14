import { describe, expect, it } from "vitest";
import { fireEvent, screen } from "@testing-library/react";
import { ApiError } from "../api/errors";
import { createTestServices, renderGameApp } from "./gameTestUtils";

describe("battle flow", () => {
  it("prepares, starts a battle and shows the result", async () => {
    renderGameApp("/encounters/e4/prepare");
    expect(await screen.findByText("Your lineup")).toBeTruthy();
    expect(screen.getByText(/still have unspent stat points/)).toBeTruthy();

    const start = screen.getByRole("button", { name: "Start battle" }) as HTMLButtonElement;
    fireEvent.click(start);
    expect(await screen.findByText("Victory!")).toBeTruthy();
    expect(screen.getByText("Rewards")).toBeTruthy();
    expect(screen.getByText("Battle log")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Spend stat points" })).toBeTruthy();
    expect(screen.getByRole("link", { name: /Fight this encounter again/ }).getAttribute("href")).toBe("/encounters/e4/prepare");
  });

  it("keeps the start button disabled for a locked encounter", async () => {
    renderGameApp("/encounters/e5/prepare");
    await screen.findByText("Your lineup");
    expect((screen.getByRole("button", { name: "Start battle" }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.getByText(/locked and cannot be started/)).toBeTruthy();
  });

  it("shows an error when the battle fails and allows another try", async () => {
    const base = createTestServices();
    const services = createTestServices({}, { battles: { startBattle: () => Promise.reject(new Error("Simulator unavailable")) } });
    services.encounters = base.encounters;
    renderGameApp("/encounters/e4/prepare", services);
    fireEvent.click(await screen.findByRole("button", { name: "Start battle" }));
    expect(await screen.findByText("Simulator unavailable")).toBeTruthy();
    expect((screen.getByRole("button", { name: "Start battle" }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("links the monsters with unspent points to their detail pages", async () => {
    renderGameApp("/encounters/e4/prepare");
    await screen.findByText("Your lineup");
    expect(screen.getByRole("link", { name: "Fierce Fox" }).getAttribute("href")).toBe("/collection/m1");
    expect(screen.getByRole("link", { name: "Calm Drake" }).getAttribute("href")).toBe("/collection/m2");
  });

  it("explains why a battle cannot start with an empty team", async () => {
    const base = createTestServices();
    const services = createTestServices({}, { teams: { ...base.teams, getTeam: () => Promise.resolve({ monsterIds: [] }) } });
    renderGameApp("/encounters/e4/prepare", services);
    await screen.findByText("Your lineup");
    expect(screen.getByRole("alert").textContent).toMatch(/at least 1 monster/i);
    expect((screen.getByRole("button", { name: "Start battle" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("shows a not-found state for an unknown battle result", async () => {
    renderGameApp("/encounters/nope/result");
    expect(await screen.findByText("Battle not found")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Go to battle history" })).toBeTruthy();
  });

  it("shows an error when the battle result cannot be loaded and recovers on retry", async () => {
    let fail = true;
    const base = createTestServices();
    const services = createTestServices(
      {},
      {
        history: {
          ...base.history,
          getBattle: (id) => (fail ? Promise.reject(new ApiError(500, "X", "History unavailable")) : base.history.getBattle(id)),
        },
      },
    );
    renderGameApp("/encounters/nope/result", services);
    expect(await screen.findByRole("alert")).toBeTruthy();
    expect(screen.getByText("History unavailable")).toBeTruthy();

    fail = false;
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("Battle not found")).toBeTruthy();
  });
});
