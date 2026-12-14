-- Assumes the battle table is named "battle" (see V20261125_1817__battle.sql / V20261128_1436__battle_rewards.sql).
ALTER TABLE battle
    ADD COLUMN xp_rewards JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN level_ups  JSONB NOT NULL DEFAULT '[]'::jsonb;
