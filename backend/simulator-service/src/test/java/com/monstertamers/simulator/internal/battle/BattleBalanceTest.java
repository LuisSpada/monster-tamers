package com.monstertamers.simulator.internal.battle;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BattleBalanceTest {

    private static final UUID MEADOW_SCOUTS_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OLD_QUARRY_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID MOSSY_RUINS_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID MISTY_FOREST_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID FROSTPEAK_SUMMIT_ID = UUID.fromString("00000000-0000-0000-0000-000000000005");

    private final BattleService battleService = new BattleService();

    @Test
    void starterTriosReliablyClearMeadowScouts() {
        int shamanTrioKoWins = countKnockoutWins(meadowScouts(), seed -> starterShamanTrio(1, seed), 10);
        int tricksterTrioKoWins = countKnockoutWins(meadowScouts(), seed -> starterTricksterTrio(1, seed), 10);

        assertThat(shamanTrioKoWins).isGreaterThanOrEqualTo(9);
        assertThat(tricksterTrioKoWins).isGreaterThanOrEqualTo(9);
    }

    @Test
    void levelTwoStarterTrioClearsOldQuarry() {
        int koWins = countKnockoutWins(oldQuarry(), seed -> starterShamanTrio(2, seed), 10);

        assertThat(koWins).isGreaterThanOrEqualTo(8);
    }

    @Test
    void mistyForestPunishesLevelOneTeamButRewardsLevelFiveTeam() {
        int levelOneWins = countWins(mistyForest(), seed -> starterShamanTrio(1, seed), 10);
        int levelFiveKoWins = countKnockoutWins(mistyForest(), seed -> starterShamanTrio(5, seed), 10);

        assertThat(levelOneWins).isLessThanOrEqualTo(2);
        assertThat(levelFiveKoWins).isGreaterThanOrEqualTo(8);
    }

    @Test
    void frostTitanDefeatsUnderleveledAndStunlockTeams() {
        int levelTwoWins = countWins(frostpeakSummit(), seed -> starterShamanTrio(2, seed), 10);
        int tripleTricksterWins = countWins(frostpeakSummit(), seed -> tripleTricksterTeam(3, seed), 10);

        assertThat(levelTwoWins).isLessThanOrEqualTo(1);
        assertThat(tripleTricksterWins).isEqualTo(0);
    }

    @Test
    void leveledBalancedTeamsDefeatFrostTitanByKnockout() {
        int shamanTrioKoWins = countKnockoutWins(frostpeakSummit(), seed -> starterShamanTrio(10, seed), 10);
        int tricksterTrioKoWins = countKnockoutWins(frostpeakSummit(), seed -> starterTricksterTrio(10, seed), 10);

        assertThat(shamanTrioKoWins).isGreaterThanOrEqualTo(9);
        assertThat(tricksterTrioKoWins).isGreaterThanOrEqualTo(9);
    }

    @Test
    void balancedTeamOutperformsMonoShamanTeamInMossyRuins() {
        int balancedWins = countWins(mossyRuins(), seed -> starterShamanTrio(4, seed), 10);
        int monoShamanWins = countWins(mossyRuins(), seed -> tripleShamanTeam(4, seed), 10);

        assertThat(balancedWins).isGreaterThan(monoShamanWins);
    }

    private int countWins(
            BattleRequest.EncounterInput encounter,
            java.util.function.IntFunction<List<BattleRequest.MonsterInput>> teamFactory,
            int trials
    ) {
        int wins = 0;
        for (int trial = 1; trial <= trials; trial++) {
            BattleResponse response = battleService.simulate(
                    new BattleRequest(encounter, teamFactory.apply(trial))
            );
            if ("victory".equals(response.outcome())) {
                wins++;
            }
        }
        return wins;
    }

    private int countKnockoutWins(
            BattleRequest.EncounterInput encounter,
            java.util.function.IntFunction<List<BattleRequest.MonsterInput>> teamFactory,
            int trials
    ) {
        int koWins = 0;
        int enemyCount = encounter.opponents().size();
        for (int trial = 1; trial <= trials; trial++) {
            BattleResponse response = battleService.simulate(
                    new BattleRequest(encounter, teamFactory.apply(trial))
            );
            long defeatedEnemies = response.events().stream()
                    .filter(event -> "player".equals(event.side()) && "defeat".equals(event.kind()))
                    .count();
            if ("victory".equals(response.outcome()) && defeatedEnemies == enemyCount) {
                koWins++;
            }
        }
        return koWins;
    }

    private List<BattleRequest.MonsterInput> starterShamanTrio(int level, int seedOffset) {
        return List.of(
                fierceFox(level, seedOffset, 1),
                sturdyCub(level, seedOffset, 2),
                calmDrake(level, seedOffset, 3)
        );
    }

    private List<BattleRequest.MonsterInput> starterTricksterTrio(int level, int seedOffset) {
        return List.of(
                fierceFox(level, seedOffset, 1),
                sturdyCub(level, seedOffset, 2),
                slyRaccoon(level, seedOffset, 3)
        );
    }

    private List<BattleRequest.MonsterInput> tripleTricksterTeam(int level, int seedOffset) {
        return List.of(
                slyRaccoon(level, seedOffset, 1),
                slyRaccoon(level, seedOffset, 2),
                slyRaccoon(level, seedOffset, 3)
        );
    }

    private List<BattleRequest.MonsterInput> tripleShamanTeam(int level, int seedOffset) {
        return List.of(
                calmDrake(level, seedOffset, 1),
                calmDrake(level, seedOffset, 2),
                calmDrake(level, seedOffset, 3)
        );
    }

    /**
     * Species base stats from V20261127_2130__monster_species_and_instance.sql
     * plus realistic MonsterProgression stat-point spending (1 point per level above 1).
     */
    private BattleRequest.MonsterInput fierceFox(int level, int seedOffset, int slot) {
        int points = Math.max(0, level - 1);
        int strengthPoints = (points * 2 + 1) / 3;
        int hpPoints = points - strengthPoints;
        return new BattleRequest.MonsterInput(
                monsterId(seedOffset, slot),
                "Fierce Fox",
                "Fighter",
                level,
                new BattleRequest.StatsInput(15 + strengthPoints * 3, 100 + hpPoints * 15, 62, 42)
        );
    }

    private BattleRequest.MonsterInput sturdyCub(int level, int seedOffset, int slot) {
        int points = Math.max(0, level - 1);
        int hpPoints = (points * 2 + 1) / 3;
        int strengthPoints = points - hpPoints;
        return new BattleRequest.MonsterInput(
                monsterId(seedOffset, slot),
                "Sturdy Cub",
                "Guardian",
                level,
                new BattleRequest.StatsInput(9 + strengthPoints * 3, 140 + hpPoints * 15, 55, 30)
        );
    }

    private BattleRequest.MonsterInput calmDrake(int level, int seedOffset, int slot) {
        int points = Math.max(0, level - 1);
        int hpPoints = points / 2;
        int strengthPoints = points - hpPoints;
        return new BattleRequest.MonsterInput(
                monsterId(seedOffset, slot),
                "Calm Drake",
                "Shaman",
                level,
                new BattleRequest.StatsInput(6 + strengthPoints * 3, 92 + hpPoints * 15, 65, 42)
        );
    }

    private BattleRequest.MonsterInput slyRaccoon(int level, int seedOffset, int slot) {
        int points = Math.max(0, level - 1);
        int strengthPoints = points / 2;
        int agilityPoints = points - strengthPoints;
        return new BattleRequest.MonsterInput(
                monsterId(seedOffset, slot),
                "Sly Raccoon",
                "Trickster",
                level,
                new BattleRequest.StatsInput(8 + strengthPoints * 3, 85, 70, 60 + agilityPoints * 4)
        );
    }

    private UUID monsterId(int seedOffset, int slot) {
        return UUID.fromString(
                String.format("10000000-0000-0000-%04d-%012d", seedOffset, slot)
        );
    }

    private BattleRequest.EncounterInput meadowScouts() {
        return new BattleRequest.EncounterInput(
                MEADOW_SCOUTS_ID,
                "Meadow Scouts",
                false,
                List.of(
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000001"),
                                "Meadow Pup",
                                "Fighter",
                                1
                        ),
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000002"),
                                "Field Mouse",
                                "Trickster",
                                1
                        )
                )
        );
    }

    private BattleRequest.EncounterInput oldQuarry() {
        return new BattleRequest.EncounterInput(
                OLD_QUARRY_ID,
                "Old Quarry",
                false,
                List.of(
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000003"),
                                "Rock Cub",
                                "Guardian",
                                2
                        ),
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000004"),
                                "Quarry Boar",
                                "Fighter",
                                2
                        )
                )
        );
    }

    private BattleRequest.EncounterInput mossyRuins() {
        return new BattleRequest.EncounterInput(
                MOSSY_RUINS_ID,
                "Mossy Ruins",
                false,
                List.of(
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000005"),
                                "Ruin Wisp",
                                "Shaman",
                                3
                        ),
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000006"),
                                "Moss Gecko",
                                "Trickster",
                                3
                        ),
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000007"),
                                "Stone Newt",
                                "Guardian",
                                3
                        )
                )
        );
    }

    private BattleRequest.EncounterInput mistyForest() {
        return new BattleRequest.EncounterInput(
                MISTY_FOREST_ID,
                "Misty Forest",
                false,
                List.of(
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000008"),
                                "Fog Wolf",
                                "Fighter",
                                3
                        ),
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000009"),
                                "Forest Scout",
                                "Trickster",
                                3
                        ),
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000010"),
                                "Mist Owl",
                                "Shaman",
                                4
                        )
                )
        );
    }

    private BattleRequest.EncounterInput frostpeakSummit() {
        return new BattleRequest.EncounterInput(
                FROSTPEAK_SUMMIT_ID,
                "Frostpeak Summit",
                true,
                List.of(
                        new BattleRequest.OpponentInput(
                                UUID.fromString("10000000-0000-0000-0000-000000000011"),
                                "Frost Titan",
                                "Guardian",
                                10
                        )
                )
        );
    }
}