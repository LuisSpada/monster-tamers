package com.monstertamers.monster.internal.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "monster")
@Getter
@Setter
public class Monster {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "species_id", nullable = false)
    private MonsterSpecies species;

    @Column(name = "nickname")
    private String nickname;

    @Column(name = "level", nullable = false)
    private int level;

    @Column(name = "xp", nullable = false)
    private int xp;

    @Column(name = "talent", nullable = false)
    private int talent;

    @Column(name = "pending_points", nullable = false)
    private int pendingPoints;

    @Column(name = "strength", nullable = false)
    private int strength;

    @Column(name = "hp", nullable = false)
    private int hp;

    @Column(name = "accuracy", nullable = false)
    private int accuracy;

    @Column(name = "agility", nullable = false)
    private int agility;

    @Column(name = "avatar_variant", nullable = false)
    private int avatarVariant;

    @Column(name = "obtained_at", nullable = false, insertable = false, updatable = false)
    private Instant obtainedAt;

    @OneToMany(mappedBy = "monster", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    @BatchSize(size = 50)
    private List<StatUpgrade> upgrades = new ArrayList<>();

    public String getDisplayName() {
        return (nickname != null && !nickname.isBlank()) ? nickname : species.getName();
    }

    /**
     * Adds XP, levelling up as many times as needed (one pending point per level).
     * At max level XP is ignored.
     *
     * @return number of levels gained
     */
    public int grantXp(int amount) {
        if (amount <= 0 || level >= MonsterProgression.MAX_LEVEL) {
            return 0;
        }
        int fromLevel = level;
        xp += amount;
        while (level < MonsterProgression.MAX_LEVEL && xp >= MonsterProgression.xpToNext(level)) {
            xp -= MonsterProgression.xpToNext(level);
            level++;
            pendingPoints++;
        }
        if (level >= MonsterProgression.MAX_LEVEL) {
            xp = 0;
        }
        return level - fromLevel;
    }

    public boolean canUpgrade(Stat stat) {
        return MonsterProgression.canUpgrade(stat, statValue(stat));
    }

    /** Spends one pending point on {@code stat}; callers must check pending points and stat caps first. */
    public StatUpgrade spendPoint(Stat stat) {
        if (pendingPoints <= 0) {
            throw new IllegalStateException("No pending stat points");
        }
        if (!canUpgrade(stat)) {
            throw new IllegalStateException("Stat is already at its maximum value");
        }
        pendingPoints--;
        int newValue = MonsterProgression.nextStatValue(stat, statValue(stat));
        setStatValue(stat, newValue);

        StatUpgrade upgrade = new StatUpgrade();
        upgrade.setMonster(this);
        upgrade.setStat(stat);
        upgrade.setNewValue(newValue);
        upgrade.setLevelAtUpgrade(level);
        upgrade.setCreatedAt(Instant.now());
        upgrades.add(upgrade);
        return upgrade;
    }

    public int statValue(Stat stat) {
        return switch (stat) {
            case STRENGTH -> strength;
            case HP -> hp;
            case ACCURACY -> accuracy;
            case AGILITY -> agility;
        };
    }

    private void setStatValue(Stat stat, int value) {
        switch (stat) {
            case STRENGTH -> strength = value;
            case HP -> hp = value;
            case ACCURACY -> accuracy = value;
            case AGILITY -> agility = value;
        }
    }
}
