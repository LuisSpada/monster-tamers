package com.monstertamers.monster.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.monstertamers.monster.TestcontainersConfiguration;
import com.monstertamers.monster.internal.domain.Monster;
import com.monstertamers.monster.internal.domain.Stat;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class MonsterRepositoryTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");
    private static final UUID OTHER_ACCOUNT_ID = UUID.fromString("7b0f6c1e-5a56-4c0f-8a39-0b1f6f3f2a11");

    @Autowired
    private MonsterRepository monsterRepository;

    @Autowired
    private MonsterSpeciesRepository speciesRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("The owner finds the monster by id and account")
    void findByIdAndAccountId_owner_findsMonster() {
        Monster saved = save(ACCOUNT_ID, 0);
        entityManager.clear(); // read it back from the database, including its default-generated columns

        assertThat(monsterRepository.findByIdAndAccountId(saved.getId(), ACCOUNT_ID))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.getSpecies()).isNotNull();
                    assertThat(found.getTalent()).isEqualTo(100);
                    assertThat(found.getObtainedAt()).isNotNull();
                });
    }

    @Test
    @DisplayName("Another account cannot find the monster")
    void findByIdAndAccountId_otherAccount_empty() {
        Monster saved = save(ACCOUNT_ID, 0);

        assertThat(monsterRepository.findByIdAndAccountId(saved.getId(), OTHER_ACCOUNT_ID)).isEmpty();
    }

    @Test
    @DisplayName("An unknown id finds nothing")
    void findByIdAndAccountId_unknownId_empty() {
        assertThat(monsterRepository.findByIdAndAccountId(UUID.randomUUID(), ACCOUNT_ID)).isEmpty();
    }

    @Test
    @DisplayName("Collection size and pending points are counted per account")
    void countAndPendingPoints_perAccount() {
        save(ACCOUNT_ID, 2);
        save(ACCOUNT_ID, 3);
        save(OTHER_ACCOUNT_ID, 7);

        assertThat(monsterRepository.countByAccountId(ACCOUNT_ID)).isEqualTo(2);
        assertThat(monsterRepository.sumPendingPointsByAccountId(ACCOUNT_ID)).isEqualTo(5);
        assertThat(monsterRepository.countByAccountId(UUID.randomUUID())).isZero();
        assertThat(monsterRepository.sumPendingPointsByAccountId(UUID.randomUUID())).isZero();
    }

    @Test
    @DisplayName("A spent stat point and its upgrade history are persisted with the monster")
    void spendPoint_isPersistedWithUpgradeHistory() {
        Monster saved = save(ACCOUNT_ID, 1);
        saved.spendPoint(Stat.HP);
        monsterRepository.saveAndFlush(saved);
        entityManager.clear();

        Monster reloaded = monsterRepository.findByIdAndAccountId(saved.getId(), ACCOUNT_ID).orElseThrow();

        assertThat(reloaded.getHp()).isEqualTo(105);
        assertThat(reloaded.getPendingPoints()).isZero();
        assertThat(reloaded.getUpgrades()).singleElement().satisfies(upgrade -> {
            assertThat(upgrade.getStat()).isEqualTo(Stat.HP);
            assertThat(upgrade.getNewValue()).isEqualTo(105);
            assertThat(upgrade.getLevelAtUpgrade()).isEqualTo(2);
        });
    }

    private Monster save(UUID accountId, int pendingPoints) {
        Monster monster = new Monster();
        monster.setAccountId(accountId);
        monster.setSpecies(speciesRepository.findAll().getFirst());
        monster.setLevel(Math.max(1, pendingPoints + 1));
        monster.setXp(0);
        monster.setTalent(100);
        monster.setPendingPoints(pendingPoints);
        monster.setStrength(10);
        monster.setHp(100);
        monster.setAccuracy(60);
        monster.setAgility(40);
        monster.setAvatarVariant(0);
        return monsterRepository.saveAndFlush(monster);
    }
}