UPDATE encounter
SET egg_chance = 25
WHERE id = '00000000-0000-0000-0000-000000000005';

INSERT INTO encounter_reward_class (encounter_id, reward_class)
VALUES ('00000000-0000-0000-0000-000000000005', 'Guardian')
ON CONFLICT (encounter_id, reward_class) DO NOTHING;