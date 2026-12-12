package com.monstertamers.simulator.internal.battle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BattleServiceTest {

    private static final UUID ENCOUNTER_ID =
            UUID.fromString(
                    "00000000-0000-0000-0000-000000000001"
            );

    private static final UUID FIRST_MONSTER_ID =
            UUID.fromString(
                    "10000000-0000-0000-0000-000000000001"
            );

    private static final UUID SECOND_MONSTER_ID =
            UUID.fromString(
                    "10000000-0000-0000-0000-000000000002"
            );

    private static final UUID OPPONENT_ID =
            UUID.fromString(
                    "20000000-0000-0000-0000-000000000001"
            );

    private final BattleService battleService =
            new BattleService();

    @Test
    void identicalInputProducesIdenticalResult() {
        BattleRequest request = request(
                List.of(
                        monster(
                                FIRST_MONSTER_ID,
                                "Fierce Fox"
                        ),
                        monster(
                                SECOND_MONSTER_ID,
                                "Stone Bear"
                        )
                )
        );

        BattleResponse first =
                battleService.simulate(request);

        BattleResponse second =
                battleService.simulate(request);

        assertThat(second).isEqualTo(first);
    }

    @Test
    void preservesSubmittedTeamOrder() {
        BattleRequest request = request(
                List.of(
                        monster(
                                SECOND_MONSTER_ID,
                                "Stone Bear"
                        ),
                        monster(
                                FIRST_MONSTER_ID,
                                "Fierce Fox"
                        )
                )
        );

        BattleResponse response =
                battleService.simulate(request);

        assertThat(
                response.participants()
                        .stream()
                        .map(BattleParticipant::monsterId)
        ).containsExactly(
                SECOND_MONSTER_ID,
                FIRST_MONSTER_ID
        );
    }

        @Test
    void producesBattleEventsAndOutcome() {
        BattleResponse response = battleService.simulate(request(List.of(strongMonster()), 1));

        assertThat(response.id()).isNotNull();
        assertThat(response.encounterId())
                .isEqualTo(ENCOUNTER_ID);

        assertThat(response.outcome()).isEqualTo("victory");
        assertThat(response.rounds()).isBetween(1, 5);
        assertThat(response.events().getLast().message()).isEqualTo("Your team won the battle.");

        assertThat(response.events())
                .isNotEmpty();

        assertThat(response.events())
                .allSatisfy(event -> {
                    assertThat(event.id())
                            .isNotBlank();

                    assertThat(event.round())
                            .isBetween(
                                    1,
                                    response.rounds()
                            );

                    assertThat(event.side())
                            .isIn(
                                    "player",
                                    "enemy"
                            );

                    assertThat(event.kind())
                            .isIn(
                                    "damage",
                                    "heal",
                                    "control",
                                    "defeat",
                                    "info"
                            );

                    assertThat(event.message())
                            .isNotBlank();
                });
    }

    @Test
    @DisplayName("simulate defeats a weak team against a much stronger opponent")
    void simulate_outmatchedTeam_defeated() {

        // given
        BattleRequest request = request(List.of(weakMonster()), 5);

        // when
        BattleResponse response = battleService.simulate(request);

        // then
        assertThat(response.outcome()).isEqualTo("defeat");
        assertThat(response.rounds()).isBetween(1, 3);
        assertThat(response.events().getLast().message()).isEqualTo("Your team was defeated.");
    }

    @Test
    void rejectsDuplicateMonsterIds() {
        BattleRequest.MonsterInput monster =
                monster(
                        FIRST_MONSTER_ID,
                        "Fierce Fox"
                );

        BattleRequest request = request(
                List.of(
                        monster,
                        monster
                )
        );

        assertThatThrownBy(
                () -> battleService.simulate(request)
        )
                .isInstanceOf(
                        IllegalArgumentException.class
                )
                .hasMessageContaining(
                        "duplicate monster IDs"
                );
    }

    @Test
    void changingTeamOrderChangesDeterministicBattleIdentity() {
        BattleResponse first =
                battleService.simulate(
                        request(
                                List.of(
                                        monster(
                                                FIRST_MONSTER_ID,
                                                "Fierce Fox"
                                        ),
                                        monster(
                                                SECOND_MONSTER_ID,
                                                "Stone Bear"
                                        )
                                )
                        )
                );

        BattleResponse reversed =
                battleService.simulate(
                        request(
                                List.of(
                                        monster(
                                                SECOND_MONSTER_ID,
                                                "Stone Bear"
                                        ),
                                        monster(
                                                FIRST_MONSTER_ID,
                                                "Fierce Fox"
                                        )
                                )
                        )
                );

        assertThat(reversed.id())
                .isNotEqualTo(first.id());
    }

    @Test
    void agilityDeterminesTurnOrderAcrossSides() {
        BattleRequest.MonsterInput slowFighter = new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Slow Fox",
                "Fighter",
                1,
                new BattleRequest.StatsInput(15, 120, 70, 10)
        );
        BattleRequest.OpponentInput fastTrickster = new BattleRequest.OpponentInput(
                OPPONENT_ID,
                "Field Mouse",
                "Trickster",
                1
        );

        BattleResponse slowPlayerResponse = battleService.simulate(new BattleRequest(
                new BattleRequest.EncounterInput(ENCOUNTER_ID, "Agility Check", false, List.of(fastTrickster)),
                List.of(slowFighter)
        ));

        assertThat(slowPlayerResponse.events().getFirst().side()).isEqualTo("enemy");

        BattleRequest.MonsterInput fastFighter = new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Swift Fox",
                "Fighter",
                1,
                new BattleRequest.StatsInput(15, 120, 70, 80)
        );
        BattleRequest.OpponentInput slowGuardian = new BattleRequest.OpponentInput(
                OPPONENT_ID,
                "Rock Cub",
                "Guardian",
                1
        );

        BattleResponse fastPlayerResponse = battleService.simulate(new BattleRequest(
                new BattleRequest.EncounterInput(ENCOUNTER_ID, "Agility Check", false, List.of(slowGuardian)),
                List.of(fastFighter)
        ));

        assertThat(fastPlayerResponse.events().getFirst().side()).isEqualTo("player");
    }

    @Test
    void guardianRaisesShieldWallOnOpeningTurn() {
        BattleRequest.MonsterInput guardian = new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Sturdy Cub",
                "Guardian",
                2,
                new BattleRequest.StatsInput(9, 140, 55, 60)
        );

        BattleResponse response = battleService.simulate(request(List.of(guardian), 1));

        assertThat(response.events())
                .anySatisfy(event -> {
                    assertThat(event.round()).isEqualTo(1);
                    assertThat(event.side()).isEqualTo("player");
                    assertThat(event.kind()).isEqualTo("control");
                    assertThat(event.message()).contains("Shield Wall");
                });
    }

    @Test
    void shamanHealsWoundedAllyDuringCombat() {
        BattleRequest.MonsterInput frontline = new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Fierce Fox",
                "Fighter",
                1,
                new BattleRequest.StatsInput(12, 100, 62, 20)
        );
        BattleRequest.MonsterInput shaman = new BattleRequest.MonsterInput(
                SECOND_MONSTER_ID,
                "Calm Drake",
                "Shaman",
                2,
                new BattleRequest.StatsInput(6, 95, 65, 15)
        );

        BattleResponse response = battleService.simulate(request(List.of(frontline, shaman), 3));

        assertThat(response.events())
                .anySatisfy(event -> {
                    assertThat(event.side()).isEqualTo("player");
                    assertThat(event.kind()).isEqualTo("heal");
                    assertThat(event.message()).contains("healed");
                });
    }

    @Test
    void tricksterDisruptsOpponentWithoutInfiniteStunlock() {
        UUID thirdMonsterId = UUID.fromString("10000000-0000-0000-0000-000000000003");
        List<BattleRequest.MonsterInput> threeTricksters = List.of(
                new BattleRequest.MonsterInput(
                        FIRST_MONSTER_ID, "Sly Raccoon", "Trickster", 2,
                        new BattleRequest.StatsInput(6, 110, 95, 80)
                ),
                new BattleRequest.MonsterInput(
                        SECOND_MONSTER_ID, "Wily Weasel", "Trickster", 2,
                        new BattleRequest.StatsInput(6, 110, 95, 78)
                ),
                new BattleRequest.MonsterInput(
                        thirdMonsterId, "Moss Gecko", "Trickster", 2,
                        new BattleRequest.StatsInput(6, 110, 95, 76)
                )
        );

        BattleRequest.EncounterInput tankEncounter = new BattleRequest.EncounterInput(
                ENCOUNTER_ID,
                "Tank Check",
                false,
                List.of(new BattleRequest.OpponentInput(OPPONENT_ID, "Rock Cub", "Guardian", 5))
        );

        BattleResponse response = battleService.simulate(new BattleRequest(tankEncounter, threeTricksters));

        assertThat(response.events())
                .anyMatch(event -> "player".equals(event.side())
                        && "control".equals(event.kind())
                        && event.message().contains("disrupted"));

        assertThat(response.events())
                .anyMatch(event -> "enemy".equals(event.side())
                        && "control".equals(event.kind())
                        && event.message().contains("loses its turn"));

        assertThat(response.events())
                .anyMatch(event -> "enemy".equals(event.side())
                        && !event.message().contains("loses its turn"));
    }

    @Test
    void accuracyAndAgilityProduceDodgesAndCriticalHitsDeterministically() {
        BattleRequest.MonsterInput fighter = new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Fierce Fox",
                "Fighter",
                2,
                new BattleRequest.StatsInput(14, 220, 55, 42)
        );
        BattleRequest.OpponentInput agileOpponent = new BattleRequest.OpponentInput(
                OPPONENT_ID,
                "Moss Gecko",
                "Trickster",
                3
        );

        boolean sawDodge = false;
        boolean sawCrit = false;

        for (int seedIndex = 1; seedIndex <= 12; seedIndex++) {
            UUID encounterId = UUID.fromString(
                    String.format("00000000-0000-0000-0000-%012d", seedIndex)
            );
            BattleResponse response = battleService.simulate(new BattleRequest(
                    new BattleRequest.EncounterInput(encounterId, "Dodge Crit Sweep", false, List.of(agileOpponent)),
                    List.of(fighter)
            ));

            sawDodge |= response.events().stream()
                    .anyMatch(e -> "info".equals(e.kind()) && e.message().contains("dodged"));
            sawCrit |= response.events().stream()
                    .anyMatch(e -> "damage".equals(e.kind()) && e.message().contains("critical hit"));
        }

        assertThat(sawDodge).isTrue();
        assertThat(sawCrit).isTrue();
    }

    @Test
    void roundTenTiebreakerComparesRemainingHpPercentageNotRawHp() {
        BattleRequest.MonsterInput hugeHpLowDamage = new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Giant Sponge",
                "Fighter",
                1,
                new BattleRequest.StatsInput(1, 500, 100, 10)
        );
        BattleRequest.OpponentInput toughGuardian = new BattleRequest.OpponentInput(
                OPPONENT_ID,
                "Stone Newt",
                "Guardian",
                10
        );

        BattleResponse response = battleService.simulate(new BattleRequest(
                new BattleRequest.EncounterInput(ENCOUNTER_ID, "Tiebreaker Check", false, List.of(toughGuardian)),
                List.of(hugeHpLowDamage)
        ));

        assertThat(response.rounds()).isEqualTo(10);
        assertThat(response.outcome()).isEqualTo("defeat");
    }

    private BattleRequest request(
            List<BattleRequest.MonsterInput> team
    ) {
        return request(team, 1);
    }

    private BattleRequest request(List<BattleRequest.MonsterInput> team, int opponentLevel) {

        return new BattleRequest(
                new BattleRequest.EncounterInput(
                        ENCOUNTER_ID,
                        "Meadow Scouts",
                        false,
                        List.of(
                                new BattleRequest.OpponentInput(
                                        OPPONENT_ID,
                                        "Meadow Pup",
                                        "Fighter",
                                        opponentLevel
                                )
                        )
                ),
                team
        );
    }

    private BattleRequest.MonsterInput strongMonster() {

        return new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Fierce Fox",
                "Fighter",
                1,
                new BattleRequest.StatsInput(40, 200, 60, 40)
        );
    }

    private BattleRequest.MonsterInput weakMonster() {

        return new BattleRequest.MonsterInput(
                FIRST_MONSTER_ID,
                "Fierce Fox",
                "Fighter",
                1,
                new BattleRequest.StatsInput(1, 10, 60, 0)
        );
    }

    private BattleRequest.MonsterInput monster(
            UUID id,
            String name
    ) {
        return new BattleRequest.MonsterInput(
                id,
                name,
                "Fighter",
                1,
                new BattleRequest.StatsInput(
                        10,
                        100,
                        60,
                        40
                )
        );
    }
}