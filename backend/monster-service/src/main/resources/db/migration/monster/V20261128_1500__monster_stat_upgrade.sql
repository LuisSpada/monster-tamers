CREATE TABLE monster_stat_upgrade (
    id               UUID        PRIMARY KEY,
    monster_id       UUID        NOT NULL REFERENCES monster (id) ON DELETE CASCADE,
    stat             VARCHAR(16) NOT NULL CHECK (stat IN ('STRENGTH', 'HP', 'ACCURACY', 'AGILITY')),
    new_value        INT         NOT NULL CHECK (new_value > 0),
    level_at_upgrade INT         NOT NULL CHECK (level_at_upgrade >= 1),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_monster_stat_upgrade_monster ON monster_stat_upgrade (monster_id, created_at);
