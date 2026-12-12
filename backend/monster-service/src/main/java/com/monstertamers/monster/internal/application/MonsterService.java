package com.monstertamers.monster.internal.application;

import com.monstertamers.monster.internal.domain.Monster;
import com.monstertamers.monster.internal.domain.MonsterClass;
import com.monstertamers.monster.internal.domain.MonsterProgression;
import com.monstertamers.monster.internal.domain.MonsterSpecies;
import com.monstertamers.monster.internal.domain.Stat;
import com.monstertamers.monster.internal.error.MonsterErrorCode;
import com.monstertamers.monster.internal.integration.dto.AddMonsterRequest;
import com.monstertamers.monster.internal.integration.dto.ExperienceResultDto;
import com.monstertamers.monster.internal.integration.dto.GrantExperienceRequest;
import com.monstertamers.monster.internal.persistence.MonsterRepository;
import com.monstertamers.monster.internal.persistence.MonsterSpeciesRepository;
import com.monstertamers.monster.internal.web.dto.response.MonsterDto;
import com.monstertamers.monster.internal.web.mapper.MonsterMapper;
import com.monstertamers.web.error.ApiException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MonsterService {

    private static final int STARTER_COUNT = 3;
    private static final int MAX_BATTLE_TEAM_SIZE = 3;

    private final MonsterRepository monsterRepository;
    private final MonsterSpeciesRepository monsterSpeciesRepository;
    private final MonsterMapper monsterMapper;
    private final MonsterGenerator monsterGenerator;

    @Transactional(readOnly = true)
    public List<MonsterDto> findAll(UUID accountId) {
        return monsterRepository
                .findAllByAccountId(accountId)
                .stream()
                .map(monsterMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public MonsterDto findById(UUID monsterId, UUID accountId) {
        return monsterRepository
                .findByIdAndAccountId(monsterId, accountId)
                .map(monsterMapper::toDto)
                .orElseThrow(() -> new ApiException(MonsterErrorCode.MONSTER_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public List<MonsterDto> findOwnedForBattle(UUID accountId, List<UUID> monsterIds) {
        validateBattleMonsterIds(monsterIds);

        Map<UUID, Monster> monstersById =
                monsterRepository
                        .findAllByIdInAndAccountId(monsterIds, accountId)
                        .stream()
                        .collect(Collectors.toMap(Monster::getId, monster -> monster));

        if (monstersById.size() != monsterIds.size()) {
            throw new ApiException(MonsterErrorCode.TEAM_MONSTER_NOT_OWNED);
        }

        return monsterIds
                .stream()
                .map(monstersById::get)
                .map(monsterMapper::toDto)
                .toList();
    }

    @Transactional
    public void initCollection(UUID accountId) {
        if (monsterRepository.claimCollectionInit(accountId) == 0
                || monsterRepository.existsByAccountId(accountId)) {
            log.info("Account {} already has monsters, starters skipped", accountId);
            return;
        }
        List<MonsterSpecies> speciesPool = monsterSpeciesRepository.findAllByBossOnlyFalse();
        List<Monster> starters = generateStarters(speciesPool, accountId);

        monsterRepository.saveAll(starters);

        log.info("Account {} received {} starter monsters", accountId, starters.size());
    }

    private List<Monster> generateStarters(List<MonsterSpecies> speciesPool, UUID accountId) {
        Map<MonsterClass, List<MonsterSpecies>> byClass = speciesPool.stream()
                .collect(Collectors.groupingBy(MonsterSpecies::getMonsterClass));

        MonsterClass thirdClass = ThreadLocalRandom.current().nextBoolean()
                ? MonsterClass.SHAMAN
                : MonsterClass.TRICKSTER;
        List<MonsterClass> targetClasses = List.of(
                MonsterClass.FIGHTER,
                MonsterClass.GUARDIAN,
                thirdClass
        );

        List<Monster> starters = new ArrayList<>(STARTER_COUNT);
        Set<UUID> usedSpeciesIds = new HashSet<>();

        for (MonsterClass targetClass : targetClasses) {
            List<MonsterSpecies> candidates = byClass.getOrDefault(targetClass, List.of());
            if (candidates.isEmpty() && targetClass == thirdClass) {
                MonsterClass alternate = thirdClass == MonsterClass.SHAMAN
                        ? MonsterClass.TRICKSTER
                        : MonsterClass.SHAMAN;
                candidates = byClass.getOrDefault(alternate, List.of());
            }
            List<MonsterSpecies> pool = candidates.isEmpty() ? speciesPool : candidates;
            List<MonsterSpecies> unused = pool.stream()
                    .filter(s -> s.getId() == null || !usedSpeciesIds.contains(s.getId()))
                    .toList();
            Monster monster = monsterGenerator.generateRandom(unused.isEmpty() ? pool : unused);
            if (monster.getSpecies() != null && monster.getSpecies().getId() != null) {
                usedSpeciesIds.add(monster.getSpecies().getId());
            }
            monster.setAccountId(accountId);
            starters.add(monster);
        }
        return starters;
    }

    @Transactional
    public MonsterDto addMonster(UUID accountId, AddMonsterRequest request) {

        List<MonsterSpecies> speciesPool = request.bossOnly()
                ? monsterSpeciesRepository.findAllByMonsterClassAndBossOnlyTrue(request.monsterClass())
                : monsterSpeciesRepository.findAllByMonsterClassAndBossOnlyFalse(request.monsterClass());

        Monster monster = monsterGenerator.generateRandom(speciesPool);
        monster.setAccountId(accountId);
        monsterRepository.save(monster);

        log.info(
            "Account {} received monster {} ({})",
            accountId, monster.getId(), monster.getSpecies().getName()
        );

        return monsterMapper.toDto(monster);
    }

    /** Spends one pending point on {@code stat}. Row-locked so concurrent requests cannot double-spend. */
    @Transactional
    public MonsterDto spendStatPoint(UUID monsterId, UUID accountId, Stat stat) {
        Monster monster = monsterRepository
                .findWithLockByIdAndAccountId(monsterId, accountId)
                .orElseThrow(() -> new ApiException(MonsterErrorCode.MONSTER_NOT_FOUND));

        if (monster.getPendingPoints() <= 0) {
            throw new ApiException(MonsterErrorCode.NO_STAT_POINTS);
        }

        if (!monster.canUpgrade(stat)) {
            throw new ApiException(MonsterErrorCode.STAT_AT_MAX);
        }

        monster.spendPoint(stat);

        log.info("Monster {} of account {} upgraded {}", monsterId, accountId, stat);

        return monsterMapper.toDto(monster);
    }

    /**
     * Grants post-battle experience to the given monsters. {@code baseXp} is scaled per monster by its Talent;
     * results are returned in request order.
     */
    @Transactional
    public List<ExperienceResultDto> grantExperience(UUID accountId, GrantExperienceRequest request) {
        List<UUID> ids = request.monsterIds();
        validateBattleMonsterIds(ids);

        Map<UUID, Monster> byId = monsterRepository
                .findAllWithLockByIdInAndAccountId(ids, accountId)
                .stream()
                .collect(Collectors.toMap(Monster::getId, monster -> monster));

        if (byId.size() != ids.size()) {
            throw new ApiException(MonsterErrorCode.TEAM_MONSTER_NOT_OWNED);
        }

        return ids.stream()
                .map(byId::get)
                .map(monster -> {
                    int fromLevel = monster.getLevel();
                    int gained = fromLevel >= MonsterProgression.MAX_LEVEL
                            ? 0
                            : MonsterProgression.scaleByTalent(request.baseXp(), monster.getTalent());
                    int levelsGained = monster.grantXp(gained);
                    return new ExperienceResultDto(
                            monster.getId(),
                            monster.getDisplayName(),
                            gained,
                            fromLevel,
                            monster.getLevel(),
                            levelsGained
                    );
                })
                .toList();
    }

    private void validateBattleMonsterIds(List<UUID> monsterIds) {
        if (
                monsterIds == null
                        || monsterIds.isEmpty()
                        || monsterIds.size() > MAX_BATTLE_TEAM_SIZE
                        || monsterIds.stream().anyMatch(id -> id == null)
        ) {
            throw new ApiException(MonsterErrorCode.TEAM_MONSTER_NOT_OWNED);
        }

        long uniqueIdCount = monsterIds.stream().distinct().count();

        if (uniqueIdCount != monsterIds.size()) {
            throw new ApiException(MonsterErrorCode.TEAM_DUPLICATE_MONSTER);
        }
    }
}
