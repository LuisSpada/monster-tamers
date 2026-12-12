import { describe, expect, it } from "vitest";
import { screen, within } from "@testing-library/react";
import { ClassDetailPage } from "../pages/ClassDetailPage";
import { renderPage } from "./gameTestUtils";

const render = (monsterClass: string) =>
  renderPage(<ClassDetailPage />, { route: `/classes/${monsterClass}`, path: "/classes/:monsterClass" });

describe("ClassDetailPage", () => {
  it("shows the role, progression, own monsters and species of the class", async () => {
    render("Fighter");

    expect(screen.getByRole("heading", { level: 2, name: "Fighter" })).toBeTruthy();
    expect(screen.getByText(/Role: Damage/)).toBeTruthy();
    expect(screen.getByText("+3 Strength")).toBeTruthy();
    expect(screen.getByText("+15 HP")).toBeTruthy();

    const owned = await screen.findByRole("link", { name: /Fierce Fox.*Lv\. 4/ });
    expect(owned.getAttribute("href")).toBe("/collection/m1");
    expect(screen.queryByText("Calm Drake")).toBeNull();

    const species = within(screen.getByRole("region", { name: "Fighter species" }));
    expect(species.getAllByRole("link")).toHaveLength(5);
    expect(species.getByText("Fog Wolf")).toBeTruthy();
  });

  it("shows a not-found state for an unknown class", () => {
    render("Wizard");

    expect(screen.getByText("Monster class not found")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Go to your collection" }).getAttribute("href")).toBe("/collection");
  });
});
