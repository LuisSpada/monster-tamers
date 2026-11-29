package com.monstertamers.monster.internal.domain;

/** Single source of truth for progression rules (XP curve, level cap, stat increments). */
public final class MonsterProgression {

    public static final int MAX_LEVEL = 10;

    private MonsterProgression() {
    }

    /** XP needed to go from {@code level} to {@code level + 1}. */
    public static int xpToNext(int level) {
        return level * 100;
    }

    /** How much one stat point adds. */
    public static int increment(Stat stat) {
        return switch (stat) {
            case STRENGTH, ACCURACY, AGILITY -> 1;
            case HP -> 5;
        };
    }

    /** Talent (80-120) acts as an XP percentage multiplier. */
    public static int scaleByTalent(int baseXp, int talent) {
        return (int) Math.round(baseXp * (double) talent / 100.0);
    }
}
