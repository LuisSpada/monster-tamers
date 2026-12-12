package com.monstertamers.monster.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MonsterProgressionTest {

    private Monster monster(int level, int xp, int pending) {
        Monster m = new Monster();
        m.setLevel(level);
        m.setXp(xp);
        m.setPendingPoints(pending);
        m.setStrength(10);
        m.setHp(100);
        m.setAccuracy(50);
        m.setAgility(40);
        return m;
    }

    @Test
    void grantXpBelowThresholdKeepsLevel() {
        Monster m = monster(1, 0, 0);
        assertThat(m.grantXp(60)).isZero();
        assertThat(m.getLevel()).isEqualTo(1);
        assertThat(m.getXp()).isEqualTo(60);
    }

    @Test
    void grantXpCanLevelUpMultipleTimesAndAwardsOnePointPerLevel() {
        Monster m = monster(1, 0, 0);
        assertThat(m.grantXp(300)).isEqualTo(2); // 100 for L1->2, 200 for L2->3
        assertThat(m.getLevel()).isEqualTo(3);
        assertThat(m.getXp()).isZero();
        assertThat(m.getPendingPoints()).isEqualTo(2);
    }

    @Test
    void grantXpStopsAtMaxLevel() {
        Monster m = monster(9, 0, 0);
        assertThat(m.grantXp(5000)).isEqualTo(1);
        assertThat(m.getLevel()).isEqualTo(MonsterProgression.MAX_LEVEL);
        assertThat(m.getXp()).isZero();
        assertThat(m.grantXp(100)).isZero();
    }

    @Test
    void spendPointIncreasesStatAndRecordsUpgrade() {
        Monster m = monster(3, 0, 1);
        StatUpgrade u = m.spendPoint(Stat.HP);
        assertThat(m.getHp()).isEqualTo(105);
        assertThat(m.getPendingPoints()).isZero();
        assertThat(u.getNewValue()).isEqualTo(105);
        assertThat(u.getLevelAtUpgrade()).isEqualTo(3);
        assertThat(m.getUpgrades()).containsExactly(u);
    }

    @Test
    void talentScalesXp() {
        assertThat(MonsterProgression.scaleByTalent(50, 120)).isEqualTo(60);
        assertThat(MonsterProgression.scaleByTalent(50, 80)).isEqualTo(40);
    }

    @Test
    void spendPointRejectsAccuracyAtMaximumWithoutConsumingPoint() {
        Monster m = monster(3, 0, 1);
        m.setAccuracy(MonsterProgression.MAX_ACCURACY);

        assertThat(m.canUpgrade(Stat.ACCURACY)).isFalse();
        assertThatThrownBy(() -> m.spendPoint(Stat.ACCURACY))
                .isInstanceOf(IllegalStateException.class);

        assertThat(m.getAccuracy()).isEqualTo(MonsterProgression.MAX_ACCURACY);
        assertThat(m.getPendingPoints()).isEqualTo(1);
        assertThat(m.getUpgrades()).isEmpty();
    }
}
