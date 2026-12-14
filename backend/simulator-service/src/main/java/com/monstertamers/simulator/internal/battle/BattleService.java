package com.monstertamers.simulator.internal.battle;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class BattleService {

    private static final int MAX_ROUNDS = 10;
    private static final String PLAYER_SIDE = "player";
    private static final String ENEMY_SIDE = "enemy";
    private static final int MIN_HIT_CHANCE = 45;
    private static final int MAX_HIT_CHANCE = 98;
    private static final int MIN_CRIT_CHANCE = 5;
    private static final int MAX_CRIT_CHANCE = 40;
    private static final int FIGHTER_CRIT_BONUS = 12;
    private static final int CRIT_MULTIPLIER_PERCENT = 150;
    private static final int FIGHTER_HEALTHY_THRESHOLD_PERCENT = 75;
    private static final int FIGHTER_HEALTHY_DAMAGE_PERCENT = 115;
    private static final int GUARDIAN_ARMOR_DAMAGE_PERCENT = 85;
    private static final int SHIELD_WALL_DAMAGE_PERCENT = 75;
    private static final int SHIELD_WALL_DURATION_ROUNDS = 2;
    private static final int SHIELD_WALL_COOLDOWN_ROUNDS = 4;
    private static final int SHAMAN_ATTACK_DAMAGE_PERCENT = 80;
    private static final int SHAMAN_HEAL_THRESHOLD_PERCENT = 85;
    private static final int SHAMAN_HEAL_COOLDOWN_ROUNDS = 2;
    private static final int HEAL_RECOVERY_ROUNDS = 2;
    private static final int TRICKSTER_CONTROL_COOLDOWN_ROUNDS = 2;
    private static final int BLIND_ACCURACY_PENALTY = 20;
    private static final int BLIND_DURATION_ROUNDS = 2;
    private static final int CONTROL_IMMUNITY_ROUNDS = 3;

    public BattleResponse simulate(
            BattleRequest request
    ) {
        validateUniqueTeam(request.team());

        long seed = battleSeed(request);

        List<Combatant> players = buildPlayers(request.team());

        List<Combatant> enemies = buildEnemies(
                request.encounter().opponents(),
                request.encounter().finalBoss()
        );

        List<BattleEvent> events = new ArrayList<>();

        int completedRounds = 0;

        for (
                int round = 1;
                round <= MAX_ROUNDS;
                round++
        ) {
            completedRounds = round;

            runRound(
                    round,
                    players,
                    enemies,
                    seed,
                    events
            );

            if (allDefeated(enemies) || allDefeated(players)) {
                break;
            }
        }

        String outcome = determineOutcome(
                players,
                enemies
        );

        events.add(new BattleEvent(
                eventId(seed, completedRounds, events.size()),
                completedRounds,
                "player",
                "info",
                outcome.equals("victory")
                        ? "Your team won the battle."
                        : "Your team was defeated."
        ));

        List<BattleParticipant> participants =
                request.team()
                        .stream()
                        .map(monster ->
                                new BattleParticipant(
                                        monster.id(),
                                        monster.name(),
                                        monster.monsterClass(),
                                        monster.level()
                                )
                        )
                        .toList();

        return new BattleResponse(
                deterministicUuid(
                        "battle:" + seed
                ),
                request.encounter().id(),
                request.encounter().name(),
                request.encounter().finalBoss(),
                deterministicPlayedAt(seed),
                outcome,
                completedRounds,
                participants,
                List.copyOf(events)
        );
    }

    private void validateUniqueTeam(
            List<BattleRequest.MonsterInput> team
    ) {
        Set<UUID> ids = new HashSet<>();

        for (BattleRequest.MonsterInput monster : team) {
            if (!ids.add(monster.id())) {
                throw new IllegalArgumentException(
                        "Battle team contains duplicate monster IDs"
                );
            }
        }
    }

    private void runRound(
            int round,
            List<Combatant> players,
            List<Combatant> enemies,
            long seed,
            List<BattleEvent> events
    ) {
        List<Combatant> turnOrder = buildTurnOrder(players, enemies);

        for (int turnIndex = 0; turnIndex < turnOrder.size(); turnIndex++) {
            Combatant actor = turnOrder.get(turnIndex);
            if (actor.defeated()) {
                continue;
            }

            if (actor.consumeStun()) {
                events.add(new BattleEvent(
                        eventId(seed, round, events.size()),
                        round,
                        actor.side(),
                        "control",
                        actor.name() + " is disrupted and loses its turn."
                ));
                continue;
            }

            List<Combatant> allies = PLAYER_SIDE.equals(actor.side()) ? players : enemies;
            List<Combatant> opponents = PLAYER_SIDE.equals(actor.side()) ? enemies : players;

            executeTurn(round, turnIndex, actor, allies, opponents, seed, events);

            if (allDefeated(opponents) || allDefeated(allies)) {
                return;
            }
        }

        tickRoundStatuses(players);
        tickRoundStatuses(enemies);
    }

    private void tickRoundStatuses(
            List<Combatant> combatants
    ) {
        for (Combatant combatant : combatants) {
            if (!combatant.defeated()) {
                combatant.tickEndOfRound();
            }
        }
    }

    private List<Combatant> buildTurnOrder(
            List<Combatant> players,
            List<Combatant> enemies
    ) {
        List<Combatant> active = new ArrayList<>(players.size() + enemies.size());
        for (Combatant player : players) {
            if (!player.defeated()) {
                active.add(player);
            }
        }
        for (Combatant enemy : enemies) {
            if (!enemy.defeated()) {
                active.add(enemy);
            }
        }

        active.sort(
                Comparator.comparingInt(Combatant::agility).reversed()
                        .thenComparingInt(c -> PLAYER_SIDE.equals(c.side()) ? 0 : 1)
                        .thenComparingInt(Combatant::slotIndex)
                        .thenComparing(Combatant::id)
        );
        return active;
    }

    private void executeTurn(
            int round,
            int turnIndex,
            Combatant actor,
            List<Combatant> allies,
            List<Combatant> opponents,
            long seed,
            List<BattleEvent> events
    ) {
        switch (actor.combatClass()) {
            case GUARDIAN -> {
                if (actor.canCastShield() && !anyShieldActive(allies)) {
                    castShieldWall(round, actor, allies, seed, events);
                    return;
                }
            }
            case SHAMAN -> {
                Combatant wounded = selectWoundedAlly(allies);
                if (actor.canCastHeal() && wounded != null) {
                    castHealingAura(round, actor, wounded, seed, events);
                    return;
                }
            }
            case TRICKSTER -> {
                Combatant target = selectControlTarget(opponents);
                if (actor.canCastControl() && target != null) {
                    castDisruption(round, turnIndex, actor, target, seed, events);
                    return;
                }
            }
            case FIGHTER -> {
                // Fighters always take offensive actions.
            }
        }

        Combatant defender = selectAttackTarget(actor, opponents);
        if (defender == null) {
            return;
        }
        performAttack(round, turnIndex, actor, defender, seed, events);
    }

    private void castShieldWall(
            int round,
            Combatant guardian,
            List<Combatant> allies,
            long seed,
            List<BattleEvent> events
    ) {
        for (Combatant ally : allies) {
            if (!ally.defeated()) {
                ally.applyShield(SHIELD_WALL_DURATION_ROUNDS);
            }
        }
        guardian.startShieldCooldown(SHIELD_WALL_COOLDOWN_ROUNDS);

        events.add(new BattleEvent(
                eventId(seed, round, events.size()),
                round,
                guardian.side(),
                "control",
                guardian.name() + " raised Shield Wall, reducing incoming damage for the team."
        ));
    }

    private void castHealingAura(
            int round,
            Combatant shaman,
            Combatant target,
            long seed,
            List<BattleEvent> events
    ) {
        int rawHeal = 10 + shaman.strength() + shaman.level() * 2;
        int healed = target.heal(rawHeal);
        if (healed <= 0) {
            return;
        }
        shaman.startHealCooldown(SHAMAN_HEAL_COOLDOWN_ROUNDS);
        target.startHealRecovery(HEAL_RECOVERY_ROUNDS);

        events.add(new BattleEvent(
                eventId(seed, round, events.size()),
                round,
                shaman.side(),
                "heal",
                shaman.name() + " healed " + target.name() + " for " + healed + " HP."
        ));
    }

    private void castDisruption(
            int round,
            int turnIndex,
            Combatant trickster,
            Combatant target,
            long seed,
            List<BattleEvent> events
    ) {
        trickster.startControlCooldown(TRICKSTER_CONTROL_COOLDOWN_ROUNDS);

        int hitChance = hitChancePercent(trickster, target);
        int hitRoll = rollPercent(seed, rollKey(round, turnIndex, trickster, 1));
        if (hitRoll >= hitChance) {
            events.add(new BattleEvent(
                    eventId(seed, round, events.size()),
                    round,
                    trickster.side(),
                    "info",
                    target.name() + " resisted " + trickster.name() + "'s disruption."
            ));
            return;
        }

        target.applyDisruption(BLIND_DURATION_ROUNDS);

        events.add(new BattleEvent(
                eventId(seed, round, events.size()),
                round,
                trickster.side(),
                "control",
                trickster.name() + " disrupted " + target.name() + ", forcing them to lose their next turn."
        ));
    }

    private void performAttack(
            int round,
            int turnIndex,
            Combatant attacker,
            Combatant defender,
            long seed,
            List<BattleEvent> events
    ) {
        int hitChance = hitChancePercent(attacker, defender);
        int hitRoll = rollPercent(seed, rollKey(round, turnIndex, attacker, 1));
        if (hitRoll >= hitChance) {
            events.add(new BattleEvent(
                    eventId(seed, round, events.size()),
                    round,
                    attacker.side(),
                    "info",
                    defender.name() + " dodged " + attacker.name() + "'s attack."
            ));
            return;
        }

        int critChance = critChancePercent(attacker);
        boolean critical = rollPercent(seed, rollKey(round, turnIndex, attacker, 2)) < critChance;
        int damage = calculateDamage(attacker, defender, round, turnIndex, critical, seed);

        defender.takeDamage(damage);

        String message = critical
                ? attacker.name() + " landed a critical hit on " + defender.name() + " for " + damage + " damage!"
                : attacker.name() + " dealt " + damage + " damage to " + defender.name() + ".";

        events.add(new BattleEvent(
                eventId(seed, round, events.size()),
                round,
                attacker.side(),
                "damage",
                message
        ));

        if (defender.defeated()) {
            events.add(new BattleEvent(
                    eventId(seed, round, events.size()),
                    round,
                    attacker.side(),
                    "defeat",
                    defender.name() + " was defeated."
            ));
        }
    }

    private int hitChancePercent(
            Combatant attacker,
            Combatant defender
    ) {
        int effectiveAccuracy = attacker.accuracy()
                - (attacker.isBlinded() ? BLIND_ACCURACY_PENALTY : 0);
        int rawChance = 70 + (effectiveAccuracy - defender.agility()) / 2;
        return Math.clamp(rawChance, MIN_HIT_CHANCE, MAX_HIT_CHANCE);
    }

    private int critChancePercent(
            Combatant attacker
    ) {
        int baseCrit = 5
                + Math.max(0, attacker.accuracy() - 50) / 5
                + attacker.agility() / 20;
        if (attacker.combatClass() == CombatClass.FIGHTER) {
            baseCrit += FIGHTER_CRIT_BONUS;
        }
        return Math.clamp(baseCrit, MIN_CRIT_CHANCE, MAX_CRIT_CHANCE);
    }

    private int calculateDamage(
            Combatant attacker,
            Combatant defender,
            int round,
            int turnIndex,
            boolean critical,
            long seed
    ) {
        int variation = (rollPercent(seed, rollKey(round, turnIndex, attacker, 3)) % 7) - 3;

        int attack = attacker.strength() * 2 + attacker.level() * 2;
        int defence = defender.level() + defender.agility() / 12;

        int damage = Math.max(1, attack - defence + variation);

        if (attacker.combatClass() == CombatClass.FIGHTER
                && attacker.remainingHp() * 100 >= attacker.maxHp() * FIGHTER_HEALTHY_THRESHOLD_PERCENT) {
            damage = Math.max(1, (damage * FIGHTER_HEALTHY_DAMAGE_PERCENT + 50) / 100);
        }

        if (attacker.combatClass() == CombatClass.SHAMAN) {
            damage = Math.max(1, (damage * SHAMAN_ATTACK_DAMAGE_PERCENT) / 100);
        }

        if (critical) {
            damage = Math.max(damage + 1, (damage * CRIT_MULTIPLIER_PERCENT) / 100);
        }

        if (defender.combatClass() == CombatClass.GUARDIAN) {
            damage = Math.max(1, (damage * GUARDIAN_ARMOR_DAMAGE_PERCENT) / 100);
        }

        if (defender.hasShield()) {
            damage = Math.max(1, (damage * SHIELD_WALL_DAMAGE_PERCENT) / 100);
        }

        return damage;
    }

    private long rollKey(
            int round,
            int turnIndex,
            Combatant actor,
            int channel
    ) {
        return (round * 1_000_003L)
                + (turnIndex * 10_007L)
                + (channel * 131L)
                + actor.id().getLeastSignificantBits();
    }

    private int rollPercent(
            long seed,
            long streamKey
    ) {
        long z = seed ^ (streamKey * 0x9E3779B97F4A7C15L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return Math.floorMod(z, 100);
    }

    private String determineOutcome(
            List<Combatant> players,
            List<Combatant> enemies
    ) {
        if (allDefeated(enemies)) {
            return "victory";
        }

        if (allDefeated(players)) {
            return "defeat";
        }

        long playerRemaining = remainingHp(players);
        long playerMax = maxHp(players);
        long enemyRemaining = remainingHp(enemies);
        long enemyMax = maxHp(enemies);

        return playerRemaining * enemyMax >= enemyRemaining * playerMax
                ? "victory"
                : "defeat";
    }

    private long remainingHp(
            List<Combatant> combatants
    ) {
        return combatants
                .stream()
                .mapToLong(Combatant::remainingHp)
                .sum();
    }

    private long maxHp(
            List<Combatant> combatants
    ) {
        return Math.max(
                1L,
                combatants
                        .stream()
                        .mapToLong(Combatant::maxHp)
                        .sum()
        );
    }

    private boolean allDefeated(
            List<Combatant> combatants
    ) {
        return combatants
                .stream()
                .allMatch(Combatant::defeated);
    }

    private boolean anyShieldActive(
            List<Combatant> combatants
    ) {
        return combatants
                .stream()
                .anyMatch(combatant -> !combatant.defeated() && combatant.hasShield());
    }

    private Combatant selectWoundedAlly(
            List<Combatant> allies
    ) {
        Combatant mostWounded = null;
        for (Combatant ally : allies) {
            if (ally.defeated() || !ally.canBeHealed()) {
                continue;
            }
            if ((long) ally.remainingHp() * 100L >= (long) ally.maxHp() * SHAMAN_HEAL_THRESHOLD_PERCENT) {
                continue;
            }
            if (mostWounded == null
                    || (long) ally.remainingHp() * mostWounded.maxHp()
                    < (long) mostWounded.remainingHp() * ally.maxHp()) {
                mostWounded = ally;
            }
        }
        return mostWounded;
    }

    private Combatant selectControlTarget(
            List<Combatant> opponents
    ) {
        Combatant bestTarget = null;
        int bestThreat = -1;
        for (Combatant opponent : opponents) {
            if (opponent.defeated() || !opponent.canBeDisrupted()) {
                continue;
            }
            int threat = opponent.strength() + opponent.level() * 2;
            if (threat > bestThreat) {
                bestThreat = threat;
                bestTarget = opponent;
            }
        }
        return bestTarget;
    }

    private Combatant selectAttackTarget(
            Combatant attacker,
            List<Combatant> opponents
    ) {
        if (attacker.combatClass() == CombatClass.FIGHTER) {
            Combatant lowHpTarget = lowestHpRatioBelowHalf(opponents);
            if (lowHpTarget != null) {
                return lowHpTarget;
            }
        }

        for (Combatant opponent : opponents) {
            if (!opponent.defeated() && opponent.combatClass() == CombatClass.GUARDIAN) {
                return opponent;
            }
        }

        for (Combatant opponent : opponents) {
            if (!opponent.defeated()) {
                return opponent;
            }
        }
        return null;
    }

    private Combatant lowestHpRatioBelowHalf(
            List<Combatant> opponents
    ) {
        Combatant lowest = null;
        for (Combatant opponent : opponents) {
            if (opponent.defeated()) {
                continue;
            }
            if ((long) opponent.remainingHp() * 2L >= opponent.maxHp()) {
                continue;
            }
            if (lowest == null
                    || (long) opponent.remainingHp() * lowest.maxHp()
                    < (long) lowest.remainingHp() * opponent.maxHp()) {
                lowest = opponent;
            }
        }
        return lowest;
    }

    private List<Combatant> buildPlayers(
            List<BattleRequest.MonsterInput> team
    ) {
        List<Combatant> players = new ArrayList<>(team.size());
        for (int index = 0; index < team.size(); index++) {
            players.add(toPlayerCombatant(team.get(index), index));
        }
        return List.copyOf(players);
    }

    private List<Combatant> buildEnemies(
            List<BattleRequest.OpponentInput> opponents,
            boolean finalBoss
    ) {
        List<Combatant> enemies = new ArrayList<>(opponents.size());
        for (int index = 0; index < opponents.size(); index++) {
            enemies.add(toEnemyCombatant(opponents.get(index), index, finalBoss));
        }
        return List.copyOf(enemies);
    }

    private Combatant toPlayerCombatant(
            BattleRequest.MonsterInput monster,
            int slotIndex
    ) {
        BattleRequest.StatsInput stats =
                monster.stats();

        return new Combatant(
                monster.id(),
                monster.name(),
                CombatClass.from(monster.monsterClass()),
                PLAYER_SIDE,
                slotIndex,
                monster.level(),
                stats.strength(),
                stats.hp(),
                stats.accuracy(),
                stats.agility()
        );
    }

    private Combatant toEnemyCombatant(
            BattleRequest.OpponentInput opponent,
            int slotIndex,
            boolean finalBoss
    ) {
        CombatClass combatClass = CombatClass.from(opponent.monsterClass());
        int level = opponent.level();

        int strength = combatClass.enemyStrength(level);
        int hp = combatClass.enemyHp(level);
        int accuracy = combatClass.enemyAccuracy(level);
        int agility = combatClass.enemyAgility(level);

        if (finalBoss) {
            strength = (strength * 230) / 100;
            hp = (hp * 200) / 100;
            accuracy = Math.min(95, accuracy + 25);
            agility = agility + 10;
        }

        return new Combatant(
                opponent.id(),
                opponent.name(),
                combatClass,
                ENEMY_SIDE,
                slotIndex,
                level,
                strength,
                hp,
                accuracy,
                agility
        );

    }

    private long battleSeed(
            BattleRequest request
    ) {
        StringBuilder value = new StringBuilder(
                request.encounter()
                        .id()
                        .toString()
        );

        for (
                BattleRequest.MonsterInput monster
                : request.team()
        ) {
            value.append(':')
                    .append(monster.id());
        }

        return value
                .toString()
                .hashCode();
    }

    private String eventId(
            long seed,
            int round,
            int index
    ) {
        return deterministicUuid(
                "event:"
                        + seed
                        + ":"
                        + round
                        + ":"
                        + index
        ).toString();
    }

    private UUID deterministicUuid(
            String value
    ) {
        return UUID.nameUUIDFromBytes(
                value.getBytes(
                        StandardCharsets.UTF_8
                )
        );
    }

    private Instant deterministicPlayedAt(
            long seed
    ) {
        long seconds =
                Math.floorMod(
                        seed,
                        31_536_000L
                );

        return Instant.parse(
                "2026-01-01T00:00:00Z"
        ).plusSeconds(seconds);
    }

    private enum CombatClass {
        FIGHTER(13, 1, 1, 90, 8, 58, 1, 38, 1),
        GUARDIAN(8, 1, 1, 128, 12, 54, 1, 26, 1),
        SHAMAN(6, 1, 2, 86, 7, 64, 1, 40, 1),
        TRICKSTER(8, 1, 1, 78, 6, 68, 1, 58, 1);

        private final int baseStrength;
        private final int strengthNumerator;
        private final int strengthDivisor;
        private final int baseHp;
        private final int hpPerLevel;
        private final int baseAccuracy;
        private final int accuracyPerLevel;
        private final int baseAgility;
        private final int agilityPerLevel;

        CombatClass(
                int baseStrength,
                int strengthNumerator,
                int strengthDivisor,
                int baseHp,
                int hpPerLevel,
                int baseAccuracy,
                int accuracyPerLevel,
                int baseAgility,
                int agilityPerLevel
        ) {
            this.baseStrength = baseStrength;
            this.strengthNumerator = strengthNumerator;
            this.strengthDivisor = strengthDivisor;
            this.baseHp = baseHp;
            this.hpPerLevel = hpPerLevel;
            this.baseAccuracy = baseAccuracy;
            this.accuracyPerLevel = accuracyPerLevel;
            this.baseAgility = baseAgility;
            this.agilityPerLevel = agilityPerLevel;
        }

        private static CombatClass from(String rawClass) {
            if (rawClass == null) {
                throw new IllegalArgumentException("Monster class must not be null");
            }
            return CombatClass.valueOf(rawClass.toUpperCase(Locale.ROOT));
        }

        private int enemyStrength(int level) {
            int extraLevels = Math.max(0, level - 1);
            return baseStrength + (extraLevels * strengthNumerator) / strengthDivisor;
        }

        private int enemyHp(int level) {
            int extraLevels = Math.max(0, level - 1);
            return baseHp + extraLevels * hpPerLevel;
        }

        private int enemyAccuracy(int level) {
            int extraLevels = Math.max(0, level - 1);
            return Math.min(95, baseAccuracy + extraLevels * accuracyPerLevel);
        }

        private int enemyAgility(int level) {
            int extraLevels = Math.max(0, level - 1);
            return baseAgility + extraLevels * agilityPerLevel;
        }
    }

    private static final class Combatant {

        private final UUID id;
        private final String name;
        private final CombatClass combatClass;
        private final String side;
        private final int slotIndex;
        private final int level;
        private final int strength;
        private final int maxHp;
        private final int accuracy;
        private final int agility;

        private int remainingHp;
        private int shieldRounds;
        private int shieldCooldown;
        private int healCooldown;
        private int healRecoveryRounds;
        private int controlCooldown;
        private int accuracyDebuffRounds;
        private boolean stunned;
        private int controlImmunityRounds;

        private Combatant(
                UUID id,
                String name,
                CombatClass combatClass,
                String side,
                int slotIndex,
                int level,
                int strength,
                int hp,
                int accuracy,
                int agility
        ) {
            this.id = id;
            this.name = name;
            this.combatClass = combatClass;
            this.side = side;
            this.slotIndex = slotIndex;
            this.level = level;
            this.strength = strength;
            this.maxHp = Math.max(1, hp);
            this.remainingHp = this.maxHp;
            this.accuracy = accuracy;
            this.agility = agility;
        }

        private UUID id() {
            return id;
        }

        private String name() {
            return name;
        }

        private CombatClass combatClass() {
            return combatClass;
        }

        private String side() {
            return side;
        }

        private int slotIndex() {
            return slotIndex;
        }

        private int level() {
            return level;
        }

        private int strength() {
            return strength;
        }

        private int maxHp() {
            return maxHp;
        }

        private int accuracy() {
            return accuracy;
        }

        private int agility() {
            return agility;
        }

        private int remainingHp() {
            return remainingHp;
        }

        private boolean defeated() {
            return remainingHp <= 0;
        }

        private void takeDamage(
                int damage
        ) {
            remainingHp =
                    Math.max(
                            0,
                            remainingHp - damage
                    );
        }

        private int heal(int amount) {
            if (defeated() || amount <= 0) {
                return 0;
            }
            int before = remainingHp;
            remainingHp = Math.min(maxHp, remainingHp + amount);
            return remainingHp - before;
        }

        private boolean hasShield() {
            return shieldRounds > 0;
        }

        private boolean canCastShield() {
            return shieldCooldown == 0;
        }

        private void applyShield(int durationRounds) {
            shieldRounds = Math.max(shieldRounds, durationRounds);
        }

        private void startShieldCooldown(int cooldownRounds) {
            shieldCooldown = cooldownRounds;
        }

        private boolean canCastHeal() {
            return healCooldown == 0;
        }

        private void startHealCooldown(int cooldownRounds) {
            healCooldown = cooldownRounds;
        }

        private boolean canBeHealed() {
            return healRecoveryRounds == 0;
        }

        private void startHealRecovery(int recoveryRounds) {
            healRecoveryRounds = Math.max(healRecoveryRounds, recoveryRounds);
        }

        private boolean canCastControl() {
            return controlCooldown == 0;
        }

        private void startControlCooldown(int cooldownRounds) {
            controlCooldown = cooldownRounds;
        }

        private boolean isBlinded() {
            return accuracyDebuffRounds > 0;
        }

        private boolean canBeDisrupted() {
            return !stunned && controlImmunityRounds == 0;
        }

        private void applyDisruption(int blindDurationRounds) {
            stunned = true;
            accuracyDebuffRounds = Math.max(accuracyDebuffRounds, blindDurationRounds);
        }

        private boolean consumeStun() {
            if (!stunned) {
                return false;
            }
            stunned = false;
            controlImmunityRounds = CONTROL_IMMUNITY_ROUNDS;
            return true;
        }

        private void tickEndOfRound() {
            if (shieldRounds > 0) {
                shieldRounds--;
            }
            if (shieldCooldown > 0) {
                shieldCooldown--;
            }
            if (healCooldown > 0) {
                healCooldown--;
            }
            if (healRecoveryRounds > 0) {
                healRecoveryRounds--;
            }
            if (controlCooldown > 0) {
                controlCooldown--;
            }
            if (accuracyDebuffRounds > 0) {
                accuracyDebuffRounds--;
            }
            if (controlImmunityRounds > 0) {
                controlImmunityRounds--;
            }
        }
    }
}