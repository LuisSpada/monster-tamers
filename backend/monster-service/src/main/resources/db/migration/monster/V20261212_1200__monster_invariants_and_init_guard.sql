CREATE TABLE account_collection_init
(
    account_id     UUID        PRIMARY KEY,
    initialized_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Backfill accounts that already have starter monsters so retries stay idempotent
INSERT INTO account_collection_init (account_id)
SELECT DISTINCT account_id
FROM monster
ON CONFLICT DO NOTHING;

-- Sanitize any legacy rows before enforcing strict domain CHECK constraints
UPDATE monster
SET accuracy       = LEAST(100, GREATEST(1, accuracy)),
    strength       = GREATEST(1, strength),
    hp             = GREATEST(1, hp),
    agility        = GREATEST(1, agility),
    pending_points = LEAST(pending_points, level - 1),
    xp             = CASE
                         WHEN level >= 10 THEN 0
                         ELSE LEAST(xp, level * 100 - 1)
                     END
WHERE accuracy NOT BETWEEN 1 AND 100
   OR strength <= 0
   OR hp <= 0
   OR agility <= 0
   OR pending_points > level - 1
   OR (level >= 10 AND xp <> 0)
   OR (level < 10 AND xp >= level * 100);

ALTER TABLE monster
    ADD CONSTRAINT ck_monster_strength CHECK (strength > 0),
    ADD CONSTRAINT ck_monster_hp CHECK (hp > 0),
    ADD CONSTRAINT ck_monster_accuracy CHECK (accuracy BETWEEN 1 AND 100),
    ADD CONSTRAINT ck_monster_agility CHECK (agility > 0),
    ADD CONSTRAINT ck_monster_pending_points_le_level CHECK (pending_points <= level - 1),
    ADD CONSTRAINT ck_monster_xp_bounds CHECK (
        (level < 10 AND xp < level * 100) OR (level = 10 AND xp = 0)
    );