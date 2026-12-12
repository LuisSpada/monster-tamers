package com.monstertamers.monster.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.monstertamers.monster.internal.domain.Monster;
import com.monstertamers.monster.internal.domain.MonsterClass;
import com.monstertamers.monster.internal.domain.MonsterProgression;
import com.monstertamers.monster.internal.domain.MonsterSpecies;
import com.monstertamers.monster.internal.domain.Stat;
import com.monstertamers.monster.internal.integration.dto.ExperienceResultDto;
import com.monstertamers.monster.internal.integration.dto.GrantExperienceRequest;
import com.monstertamers.monster.internal.persistence.MonsterRepository;
import com.monstertamers.monster.internal.persistence.MonsterSpeciesRepository;
import com.monstertamers.monster.internal.web.mapper.MonsterMapper;
import com.monstertamers.web.error.ApiException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class MonsterServiceProgressionTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");
    private static final UUID FIRST_ID = UUID.fromString("44ed4dd1-6abd-4991-97cc-86bf95429a10");
    private static final UUID SECOND_ID = UUID.fromString("729827c5-0848-4898-bd4a-959a6d49fb92");

    @Mock
    private MonsterRepository monsterRepository;

    @Mock
    private MonsterSpeciesRepository monsterSpeciesRepository;

    @Mock
    private MonsterMapper monsterMapper;

    @Mock
    private MonsterGenerator monsterGenerator;

    @InjectMocks
    private MonsterService monsterService;

    @Test
    void spendStatPointIncreasesStatAndConsumesPoint() {
        Monster monster = monster(FIRST_ID, "Fierce Fox", 3, 0, 100, 1);
        when(monsterRepository.findWithLockByIdAndAccountId(FIRST_ID, ACCOUNT_ID))
                .thenReturn(Optional.of(monster));

        monsterService.spendStatPoint(FIRST_ID, ACCOUNT_ID, Stat.HP);

        assertThat(monster.getHp()).isEqualTo(105);
        assertThat(monster.getPendingPoints()).isZero();
        assertThat(monster.getUpgrades()).hasSize(1);
    }

    @Test
    void spendStatPointWithoutPendingPointsIsConflict() {
        Monster monster = monster(FIRST_ID, "Fierce Fox", 1, 0, 100, 0);
        when(monsterRepository.findWithLockByIdAndAccountId(FIRST_ID, ACCOUNT_ID))
                .thenReturn(Optional.of(monster));

        assertThatThrownBy(() -> monsterService.spendStatPoint(FIRST_ID, ACCOUNT_ID, Stat.STRENGTH))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        assertThat(monster.getStrength()).isEqualTo(10);
    }

    @Test
    void spendStatPointOnUnknownMonsterIsNotFound() {
        when(monsterRepository.findWithLockByIdAndAccountId(FIRST_ID, ACCOUNT_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> monsterService.spendStatPoint(FIRST_ID, ACCOUNT_ID, Stat.AGILITY))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void spendStatPointAtMaxAccuracyIsConflict() {
        Monster monster = monster(FIRST_ID, "Fierce Fox", 3, 0, 100, 1);
        monster.setAccuracy(MonsterProgression.MAX_ACCURACY);
        when(monsterRepository.findWithLockByIdAndAccountId(FIRST_ID, ACCOUNT_ID))
                .thenReturn(Optional.of(monster));

        assertThatThrownBy(() -> monsterService.spendStatPoint(FIRST_ID, ACCOUNT_ID, Stat.ACCURACY))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    ApiException api = (ApiException) e;
                    assertThat(api.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.getBody().getProperties()).containsEntry("code", "monster.stat_at_max");
                });

        assertThat(monster.getAccuracy()).isEqualTo(MonsterProgression.MAX_ACCURACY);
        assertThat(monster.getPendingPoints()).isEqualTo(1);
    }

    @Test
    void grantExperienceAppliesTalentLevelsUpAndPreservesRequestOrder() {
        Monster fox = monster(FIRST_ID, "Fierce Fox", 1, 50, 120, 0);     // 50 * 1.2 = 60 -> 110 -> level 2, xp 10
        Monster drake = monster(SECOND_ID, "Calm Drake", 2, 0, 80, 0);    // 50 * 0.8 = 40 -> level 2, xp 40
        List<UUID> ids = List.of(SECOND_ID, FIRST_ID);
        when(monsterRepository.findAllWithLockByIdInAndAccountId(ids, ACCOUNT_ID))
                .thenReturn(List.of(fox, drake));

        List<ExperienceResultDto> results =
                monsterService.grantExperience(ACCOUNT_ID, new GrantExperienceRequest(ids, 50));

        assertThat(results).extracting(ExperienceResultDto::monsterId).containsExactly(SECOND_ID, FIRST_ID);
        assertThat(results.get(0).xpGained()).isEqualTo(40);
        assertThat(results.get(0).toLevel()).isEqualTo(2);
        assertThat(results.get(1).xpGained()).isEqualTo(60);
        assertThat(results.get(1).fromLevel()).isEqualTo(1);
        assertThat(results.get(1).toLevel()).isEqualTo(2);
        assertThat(results.get(1).pointsGained()).isEqualTo(1);
        assertThat(fox.getPendingPoints()).isEqualTo(1);
        assertThat(fox.getXp()).isEqualTo(10);
    }

    @Test
    void grantExperienceGivesNothingToMaxLevelMonsters() {
        Monster maxed = monster(FIRST_ID, "Gentle Newt", 10, 0, 100, 0);
        List<UUID> ids = List.of(FIRST_ID);
        when(monsterRepository.findAllWithLockByIdInAndAccountId(ids, ACCOUNT_ID))
                .thenReturn(List.of(maxed));

        List<ExperienceResultDto> results =
                monsterService.grantExperience(ACCOUNT_ID, new GrantExperienceRequest(ids, 50));

        assertThat(results.get(0).xpGained()).isZero();
        assertThat(maxed.getLevel()).isEqualTo(10);
        assertThat(maxed.getPendingPoints()).isZero();
    }

    @Test
    void grantExperienceRejectsMonstersOfOtherAccounts() {
        List<UUID> ids = List.of(FIRST_ID, SECOND_ID);
        when(monsterRepository.findAllWithLockByIdInAndAccountId(ids, ACCOUNT_ID))
                .thenReturn(List.of(monster(FIRST_ID, "Fierce Fox", 1, 0, 100, 0)));

        assertThatThrownBy(() -> monsterService.grantExperience(ACCOUNT_ID, new GrantExperienceRequest(ids, 50)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatusCode())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT));
    }

    private Monster monster(UUID id, String name, int level, int xp, int talent, int pendingPoints) {
        MonsterSpecies species = new MonsterSpecies();
        species.setId(UUID.randomUUID());
        species.setName(name);
        species.setMonsterClass(MonsterClass.FIGHTER);

        Monster monster = new Monster();
        monster.setId(id);
        monster.setAccountId(ACCOUNT_ID);
        monster.setSpecies(species);
        monster.setLevel(level);
        monster.setXp(xp);
        monster.setTalent(talent);
        monster.setPendingPoints(pendingPoints);
        monster.setStrength(10);
        monster.setHp(100);
        monster.setAccuracy(60);
        monster.setAgility(40);
        return monster;
    }
}
