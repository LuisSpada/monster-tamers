/**
 * Maps canonical monster species names (lowercase) to their pixel-art sprite
 * slugs under `public/assets/monsters/<slug>.png`.
 *
 * Species without an entry fall back cleanly to the class emoji in MonsterAvatar.
 */
export const SPECIES_SPRITE_SLUGS: Record<string, string> = {
  // Fighters (5/5)
  "fierce fox": "fierce-fox",
  "brave lynx": "brave-lynx",
  "meadow pup": "meadow-pup",
  "quarry boar": "quarry-boar",
  "fog wolf": "fog-wolf",

  // Guardians (5/5)
  "sturdy cub": "sturdy-cub",
  "wise owl": "wise-owl",
  "rock cub": "rock-cub",
  "stone newt": "stone-newt",
  "frost titan": "frost-titan",

  // Shamans (2/4 — Ruin Wisp & Mist Owl pending image-gen quota reset)
  "calm drake": "calm-drake",
  "gentle newt": "gentle-newt",
  // "ruin wisp": "ruin-wisp",
  // "mist owl": "mist-owl",

  // Tricksters (1/5 — remaining 4 pending image-gen quota reset)
  "field mouse": "field-mouse",
  // "sly raccoon": "sly-raccoon",
  // "wily weasel": "wily-weasel",
  // "moss gecko": "moss-gecko",
  // "forest scout": "forest-scout",
};

export function getSpeciesSpriteUrl(speciesName?: string): string | null {
  if (!speciesName) return null;
  const slug = SPECIES_SPRITE_SLUGS[speciesName.trim().toLowerCase()];
  return slug ? `/assets/monsters/${slug}.png` : null;
}
