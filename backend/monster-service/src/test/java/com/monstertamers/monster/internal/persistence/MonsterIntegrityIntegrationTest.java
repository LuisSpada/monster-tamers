package com.monstertamers.monster.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monstertamers.monster.TestcontainersConfiguration;
import com.monstertamers.monster.internal.application.MonsterService;
import com.monstertamers.monster.internal.application.TeamService;
import com.monstertamers.monster.internal.domain.Monster;
import com.monstertamers.monster.internal.domain.MonsterClass;
import com.monstertamers.monster.internal.integration.dto.AddMonsterRequest;
import com.monstertamers.monster.internal.integration.dto.GrantExperienceRequest;
import com.monstertamers.monster.internal.web.dto.request.SaveTeamRequest;
import com.monstertamers.monster.internal.web.dto.response.MonsterDto;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MonsterIntegrityIntegrationTest {

    @Autowired
    private MonsterService monsterService;

    @Autowired
    private TeamService teamService;

    @Autowired
    private MonsterRepository monsterRepository;

    @Autowired
    private MonsterSpeciesRepository speciesRepository;

    @Test
    @DisplayName("Concurrent initCollection calls create exactly three starter monsters")
    void concurrentInitCollectionGrantsExactlyThreeStarters() throws Exception {
        UUID accountId = UUID.randomUUID();

        runConcurrently(4, i -> {
            monsterService.initCollection(accountId);
            return null;
        });

        assertThat(monsterRepository.countByAccountId(accountId)).isEqualTo(3);
    }

    @Test
    @DisplayName("Concurrent first-time and follow-up team saves succeed without unique-key failures")
    void concurrentTeamSavesSerializeWithoutErrors() throws Exception {
        UUID accountId = UUID.randomUUID();
        monsterService.initCollection(accountId);
        List<UUID> ownedIds = monsterRepository.findAllByAccountId(accountId)
                .stream()
                .map(Monster::getId)
                .toList();

        runConcurrently(4, index -> {
            List<UUID> order = index % 2 == 0
                    ? List.of(ownedIds.get(0), ownedIds.get(1))
                    : List.of(ownedIds.get(2), ownedIds.get(0));
            teamService.save(accountId, new SaveTeamRequest(order));
            return null;
        });

        assertThat(teamService.find(accountId).getMonsterIds())
                .hasSize(2)
                .allMatch(ownedIds::contains);
    }

    @Test
    @DisplayName("Concurrent grantExperience calls with reversed monster order never deadlock or lose XP")
    void concurrentGrantExperienceInOppositeOrderDoesNotDeadlock() throws Exception {
        UUID accountId = UUID.randomUUID();
        Monster first = saveValidMonster(accountId);
        Monster second = saveValidMonster(accountId);

        runConcurrently(2, index -> {
            List<UUID> order = index == 0
                    ? List.of(first.getId(), second.getId())
                    : List.of(second.getId(), first.getId());
            monsterService.grantExperience(accountId, new GrantExperienceRequest(order, 30));
            return null;
        });

        Monster reloadedFirst = monsterRepository.findByIdAndAccountId(first.getId(), accountId).orElseThrow();
        Monster reloadedSecond = monsterRepository.findByIdAndAccountId(second.getId(), accountId).orElseThrow();
        assertThat(reloadedFirst.getXp()).isEqualTo(60);
        assertThat(reloadedSecond.getXp()).isEqualTo(60);
    }

    @Test
    @DisplayName("Database CHECK constraints reject impossible accuracy, pendingPoints, and XP states")
    void databaseRejectsInvalidMonsterInvariants() {
        Monster overAccurate = validMonster(UUID.randomUUID());
        overAccurate.setAccuracy(101);
        assertThatThrownBy(() -> monsterRepository.saveAndFlush(overAccurate))
                .isInstanceOf(DataIntegrityViolationException.class);

        Monster impossiblePending = validMonster(UUID.randomUUID());
        impossiblePending.setLevel(1);
        impossiblePending.setPendingPoints(1);
        assertThatThrownBy(() -> monsterRepository.saveAndFlush(impossiblePending))
                .isInstanceOf(DataIntegrityViolationException.class);

        Monster unlevelledXp = validMonster(UUID.randomUUID());
        unlevelledXp.setLevel(1);
        unlevelledXp.setXp(100);
        assertThatThrownBy(() -> monsterRepository.saveAndFlush(unlevelledXp))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

        @Test
    @DisplayName("Starter collections always contain three distinct non-boss classes and never Frost Titan")
    void initCollectionGrantsBalancedNonBossStarters() {
        for (int i = 0; i < 10; i++) {
            UUID accountId = UUID.randomUUID();
            monsterService.initCollection(accountId);

            List<MonsterDto> starters = monsterService.findAll(accountId);
            Set<MonsterClass> classes = starters.stream()
                    .map(MonsterDto::getMonsterClass)
                    .collect(Collectors.toSet());
            Set<String> names = starters.stream()
                    .map(MonsterDto::getName)
                    .collect(Collectors.toSet());

            assertThat(starters).hasSize(3);
            assertThat(names).hasSize(3).doesNotContain("Frost Titan");
            assertThat(classes).hasSize(3)
                    .contains(MonsterClass.FIGHTER, MonsterClass.GUARDIAN);
            assertThat(classes).anyMatch(c -> c == MonsterClass.SHAMAN || c == MonsterClass.TRICKSTER);
        }
    }

    @Test
    @DisplayName("Frost Titan only drops from bossOnly requests and never from regular Guardian eggs")
    void frostTitanOnlyDropsFromBossOnlyRequests() {
        UUID accountId = UUID.randomUUID();

        for (int i = 0; i < 25; i++) {
            MonsterDto normalGuardian = monsterService.addMonster(
                    accountId, new AddMonsterRequest(MonsterClass.GUARDIAN, false));
            assertThat(normalGuardian.getName()).isNotEqualTo("Frost Titan");
        }

        for (int i = 0; i < 5; i++) {
            MonsterDto bossDrop = monsterService.addMonster(
                    accountId, new AddMonsterRequest(MonsterClass.GUARDIAN, true));
            assertThat(bossDrop.getName()).isEqualTo("Frost Titan");
        }
    }

    private Monster saveValidMonster(UUID accountId) {
        return monsterRepository.saveAndFlush(validMonster(accountId));
    }

    private Monster validMonster(UUID accountId) {
        Monster monster = new Monster();
        monster.setAccountId(accountId);
        monster.setSpecies(speciesRepository.findAll().getFirst());
        monster.setLevel(1);
        monster.setXp(0);
        monster.setTalent(100);
        monster.setPendingPoints(0);
        monster.setStrength(10);
        monster.setHp(100);
        monster.setAccuracy(60);
        monster.setAgility(40);
        monster.setAvatarVariant(0);
        return monster;
    }

    @FunctionalInterface
    private interface IndexedTask {
        Void run(int index) throws Exception;
    }

    private void runConcurrently(int threads, IndexedTask task) throws Exception {
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                int index = i;
                Callable<Void> callable = () -> {
                    ready.countDown();
                    assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                    return task.run(index);
                };
                futures.add(executor.submit(callable));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<Void> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        }
    }
}