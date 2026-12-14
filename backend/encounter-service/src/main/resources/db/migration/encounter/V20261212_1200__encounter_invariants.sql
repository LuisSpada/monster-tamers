ALTER TABLE account_encounter_progress
    ADD CONSTRAINT ck_progress_status
        CHECK (status IN ('locked', 'available', 'cleared'));

ALTER TABLE battle
    ADD CONSTRAINT ck_battle_outcome
        CHECK (outcome IN ('victory', 'defeat')),
    ADD CONSTRAINT ck_battle_rounds
        CHECK (rounds >= 1);

ALTER TABLE encounter_opponent
    ADD CONSTRAINT ck_opponent_level
        CHECK (level >= 1),
    ADD CONSTRAINT ck_opponent_class
        CHECK (monster_class IN ('Fighter', 'Guardian', 'Shaman', 'Trickster'));

ALTER TABLE encounter_reward_class
    ADD CONSTRAINT ck_reward_class
        CHECK (reward_class IN ('Fighter', 'Guardian', 'Shaman', 'Trickster'));