import { existsSync } from "node:fs";
import { resolve } from "node:path";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { MonsterAvatar } from "../components/game/MonsterAvatar";
import { getSpeciesSpriteUrl, SPECIES_SPRITE_SLUGS } from "../domain/speciesSprites";

describe("MonsterAvatar & species sprites", () => {
  it("resolves every registered species slug to an existing PNG asset", () => {
    const publicDir = resolve(process.cwd(), "public");
    for (const [speciesName, slug] of Object.entries(SPECIES_SPRITE_SLUGS)) {
      const url = getSpeciesSpriteUrl(speciesName);
      expect(url).toBe(`/assets/monsters/${slug}.png`);
      expect(existsSync(resolve(publicDir, "assets", "monsters", `${slug}.png`))).toBe(true);
    }
  });

  it("renders the pixel-art sprite for known species and preserves role=img label", () => {
    render(<MonsterAvatar monsterClass="Fighter" speciesName="Fierce Fox" label="Fierce Fox, Fighter" />);
    const container = screen.getByRole("img", { name: "Fierce Fox, Fighter" });
    const img = container.querySelector("img");
    expect(img).not.toBeNull();
    expect(img).toHaveAttribute("src", "/assets/monsters/fierce-fox.png");
  });

  it("falls back to class emoji when speciesName is unknown or omitted", () => {
    render(<MonsterAvatar monsterClass="Trickster" speciesName="Unknown Species" variant={0} label="Unknown" />);
    const container = screen.getByRole("img", { name: "Unknown" });
    expect(container.querySelector("img")).toBeNull();
    expect(container.textContent).toContain("🦝");
  });

  it("falls back to class emoji if the sprite fails to load", () => {
    render(<MonsterAvatar monsterClass="Guardian" speciesName="Frost Titan" variant={0} label="Frost Titan" />);
    const container = screen.getByRole("img", { name: "Frost Titan" });
    const img = container.querySelector("img");
    expect(img).not.toBeNull();
    fireEvent.error(img!);
    expect(container.querySelector("img")).toBeNull();
    expect(container.textContent).toContain("🐻");
  });
});
