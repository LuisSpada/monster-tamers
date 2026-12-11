import { describe, expect, it } from "vitest";
import { screen } from "@testing-library/react";
import { SpeciesDetailPage } from "../pages/SpeciesDetailPage";
import { renderPage } from "./gameTestUtils";

const FIERCE_FOX = "20000000-0000-0000-0000-000000000001";

const render = (id: string) => renderPage(<SpeciesDetailPage />, { route: `/monsters/${id}`, path: "/monsters/:speciesId" });

describe("SpeciesDetailPage", () => {
  it("shows the image, class, base stats, skill and trait", async () => {
    render(FIERCE_FOX);
    expect(await screen.findByRole("heading", { level: 2, name: "Fierce Fox" })).toBeTruthy();
    expect(screen.getByRole("img", { name: "Fierce Fox, Fighter" })).toBeTruthy();
    expect(screen.getByText("Vampiric Strike")).toBeTruthy();
    expect(screen.getByText("Hot-headed")).toBeTruthy();
    expect(screen.getByText("Strength")).toBeTruthy();
    expect(screen.getByText("15")).toBeTruthy();
  });

  it("shows a not-found state for an unknown species", async () => {
    render("does-not-exist");
    expect(await screen.findByText("Monster species not found")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Go to all monsters" }).getAttribute("href")).toBe("/monsters");
    expect(screen.queryByRole("alert")).toBeNull();
  });
});
