import { useState } from "react";
import { CLASS_INFO } from "../../domain/classInfo";
import { getSpeciesSpriteUrl } from "../../domain/speciesSprites";
import type { MonsterClass } from "../../domain/types";
import { cn } from "../../lib/utils";

const SIZES = { sm: "h-12 w-12 text-2xl", md: "h-20 w-20 text-4xl", lg: "h-32 w-32 text-6xl" } as const;

interface MonsterAvatarProps {
  monsterClass: MonsterClass;
  speciesName?: string;
  variant?: number;
  size?: keyof typeof SIZES;
  label?: string;
  className?: string;
}

/** Species pixel-art sprite inside a class-tinted frame, with emoji fallback when no sprite exists. */
export function MonsterAvatar({ monsterClass, speciesName, variant = 0, size = "md", label, className }: MonsterAvatarProps) {
  const info = CLASS_INFO[monsterClass];
  const emoji = info.emojis[Math.abs(variant) % info.emojis.length];
  const spriteUrl = getSpeciesSpriteUrl(speciesName);
  const [failedSrc, setFailedSrc] = useState<string | null>(null);
  const showSprite = spriteUrl !== null && failedSrc !== spriteUrl;

  return (
    <div
      role="img"
      aria-label={label ?? `${monsterClass} monster`}
      className={cn(
        "grid shrink-0 place-items-center overflow-hidden rounded-xl border border-line bg-gradient-to-br shadow-inner",
        info.gradient,
        SIZES[size],
        className,
      )}
    >
      {showSprite ? (
        <img
          src={spriteUrl}
          alt=""
          aria-hidden
          onError={() => setFailedSrc(spriteUrl)}
          className="h-[88%] w-[88%] object-contain pixelated"
        />
      ) : (
        <span aria-hidden>{emoji}</span>
      )}
    </div>
  );
}
