package com.monstertamers.monster.internal.domain;

/** Single source of truth for progression rules (XP curve, level cap, stat increments). */
public final class MonsterProgression {

    public static final int MAX_LEVEL = 10;
    public static final int MAX_ACCURACY = 100;

    private MonsterProgression() {
    }

    /** XP needed to go from {@code level} to {@code level + 1}. */
    public static int xpToNext(int level) {
        return level * 100;
    }

    /** How much one stat point adds. */
    public static int increment(Stat stat) {
        return switch (stat) {
            case STRENGTH -> 3;
            case HP -> 15;
            case ACCURACY, AGILITY -> 4;
        };
    }

    /** Whether {@code stat} is still below its cap and can accept another stat point. */
    public static boolean canUpgrade(Stat stat, int currentValue) {
        return stat != Stat.ACCURACY || currentValue < MAX_ACCURACY;
    }

    /** Computes the upgraded value for {@code stat}, respecting any stat cap. */
    public static int nextStatValue(Stat stat, int currentValue) {
        int next = currentValue + increment(stat);
        return stat == Stat.ACCURACY ? Math.min(MAX_ACCURACY, next) : next;
    }

    /** Talent (80-120) acts as an XP percentage multiplier. */
    public static int scaleByTalent(int baseXp, int talent) {
        return (int) Math.round(baseXp * (double) talent / 100.0);
    }
}