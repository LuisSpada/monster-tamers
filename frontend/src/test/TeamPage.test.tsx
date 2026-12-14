import { describe, expect, it } from "vitest";
import { fireEvent, screen } from "@testing-library/react";
import { TeamPage } from "../pages/TeamPage";
import { createTestServices, renderPage } from "./gameTestUtils";

const render = () => renderPage(<TeamPage />, { route: "/team", path: "/team" });

describe("TeamPage", () => {
  it("shows the current team in order with a valid state", async () => {
    render();
    expect(await screen.findByText("Valid team")).toBeTruthy();
    const slots = screen.getByRole("list", { name: "Team slots" });
    expect(slots.textContent).toContain("Fierce Fox");
    expect(slots.textContent).toContain("Empty slot");
  });

  it("disables saving until something changes, then saves", async () => {
    render();
    const save = (await screen.findByRole("button", { name: "Save team" })) as HTMLButtonElement;
    expect(save.disabled).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: "Add Sturdy Cub to team" }));
    expect(save.disabled).toBe(false);
    fireEvent.click(save);
    expect(await screen.findByText("Team saved.")).toBeTruthy();
    expect((screen.getByRole("button", { name: "Save team" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("does not allow more than three monsters", async () => {
    render();
    fireEvent.click(await screen.findByRole("button", { name: "Add Sturdy Cub to team" }));
    expect(screen.getByText(/team is full/i)).toBeTruthy();
    expect((screen.getByRole("button", { name: "Add Sly Raccoon to team" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("blocks saving an empty team and explains why", async () => {
    render();
    fireEvent.click(await screen.findByRole("button", { name: "Remove Fierce Fox from team" }));
    fireEvent.click(screen.getByRole("button", { name: "Remove Calm Drake from team" }));
    expect(screen.getByRole("alert").textContent).toMatch(/at least 1 monster/i);
    expect((screen.getByRole("button", { name: "Save team" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("reorders the team and can reset the change", async () => {
    render();
    fireEvent.click(await screen.findByRole("button", { name: "Move Fierce Fox down" }));
    const slots = screen.getByRole("list", { name: "Team slots" });
    expect(slots.textContent?.indexOf("Calm Drake")).toBeLessThan(slots.textContent?.indexOf("Fierce Fox") ?? 0);
    fireEvent.click(screen.getByRole("button", { name: "Reset changes" }));
    expect(screen.getByRole("list", { name: "Team slots" }).textContent?.indexOf("Fierce Fox")).toBeLessThan(
      screen.getByRole("list", { name: "Team slots" }).textContent?.indexOf("Calm Drake") ?? 0,
    );
  });

  it("replaces a monster in a slot with another one", async () => {
    render();
    fireEvent.click(await screen.findByRole("button", { name: "Replace Fierce Fox" }));
    expect(screen.getByText(/Choose a monster to replace/)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Swap in Sturdy Cub" }));
    const slots = screen.getByRole("list", { name: "Team slots" });
    expect(slots.textContent).toContain("Sturdy Cub");
    expect(slots.textContent).toContain("Calm Drake");
    expect(slots.textContent).not.toContain("Fierce Fox");
    expect(screen.queryByText(/Choose a monster to replace/)).toBeNull();
    expect((screen.getByRole("button", { name: "Save team" }) as HTMLButtonElement).disabled).toBe(false);
    expect(screen.getByRole("button", { name: "Add Fierce Fox to team" })).toBeTruthy();
  });

  it("lets the user cancel replacing a monster", async () => {
    render();
    fireEvent.click(await screen.findByRole("button", { name: "Replace Fierce Fox" }));
    fireEvent.click(screen.getByRole("button", { name: "Cancel replacing Fierce Fox" }));
    expect(screen.queryByText(/Choose a monster to replace/)).toBeNull();
    expect(screen.getByRole("button", { name: "Replace Fierce Fox" }).getAttribute("aria-pressed")).toBe("false");
    expect((screen.getByRole("button", { name: "Save team" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("can swap a monster even when the team is full", async () => {
    render();
    fireEvent.click(await screen.findByRole("button", { name: "Add Sturdy Cub to team" }));
    expect((screen.getByRole("button", { name: "Add Sly Raccoon to team" }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: "Replace Calm Drake" }));
    const swap = screen.getByRole("button", { name: "Swap in Sly Raccoon" }) as HTMLButtonElement;
    expect(swap.disabled).toBe(false);
    fireEvent.click(swap);
    const slots = screen.getByRole("list", { name: "Team slots" });
    expect(slots.textContent).toContain("Sly Raccoon");
    expect(slots.textContent).not.toContain("Calm Drake");
  });

  it("offers a shortcut to the next encounter once the team is saved", async () => {
    render();
    const start = await screen.findByRole("link", { name: "Start next encounter: Misty Forest" });
    expect(start.getAttribute("href")).toBe("/encounters/e4/prepare");

    fireEvent.click(screen.getByRole("button", { name: "Add Sturdy Cub to team" }));
    expect(screen.queryByRole("link", { name: /Start next encounter/ })).toBeNull();
    expect((screen.getByRole("button", { name: /Start next encounter/ }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.getByText("Save your team before starting an encounter.")).toBeTruthy();
    expect(screen.getByText("Unsaved changes")).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: "Save team" }));
    expect(await screen.findByRole("link", { name: /Start next encounter/ })).toBeTruthy();
    expect(screen.queryByText("Unsaved changes")).toBeNull();
  });

  it("does not offer to start an encounter with an invalid team", async () => {
    render();
    fireEvent.click(await screen.findByRole("button", { name: "Remove Fierce Fox from team" }));
    fireEvent.click(screen.getByRole("button", { name: "Remove Calm Drake from team" }));
    expect((screen.getByRole("button", { name: /Start next encounter/ }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.queryByRole("link", { name: /Start next encounter/ })).toBeNull();
  });

  it("keeps working when the encounters cannot be loaded", async () => {
    const base = createTestServices();
    const services = createTestServices({}, { encounters: { ...base.encounters, listEncounters: () => Promise.reject(new Error("down")) } });
    renderPage(<TeamPage />, { route: "/team", path: "/team", services });
    expect(await screen.findByText("Valid team")).toBeTruthy();
    expect(screen.queryByText(/Start next encounter/)).toBeNull();
  });
});
