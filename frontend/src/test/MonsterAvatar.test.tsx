import { existsSync } from "node:fs";
import { resolve } from "node:path";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { MOCK_SPECIES } from "../api/mock/fixtures";
import { MonsterAvatar } from "../components/game/MonsterAvatar";
import { getSpeciesSpriteUrl, SPECIES_SPRITE_SLUGS } from "../domain/speciesSprites";

describe("MonsterAvatar & species sprites", () => {
  it("resolves every species in the 19-species catalog to an existing PNG asset", () => {
    const publicDir = resolve(process.cwd(), "public");
    expect(MOCK_SPECIES).toHaveLength(19);
    expect(Object.keys(SPECIES_SPRITE_SLUGS)).toHaveLength(19);

    for (const species of MOCK_SPECIES) {
      const url = getSpeciesSpriteUrl(species.name);
      expect(url, `missing sprite mapping for ${species.name}`).not.toBeNull();
      const filePath = resolve(publicDir, url!.replace(/^\//, ""));
      expect(existsSync(filePath), `missing PNG file ${filePath}`).toBe(true);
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
