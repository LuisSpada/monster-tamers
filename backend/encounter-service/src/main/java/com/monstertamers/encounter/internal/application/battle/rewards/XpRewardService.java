package com.monstertamers.encounter.internal.application.battle.rewards;

import com.monstertamers.encounter.internal.domain.BattleOutcome;
import com.monstertamers.encounter.internal.domain.Encounter;
import com.monstertamers.encounter.internal.domain.LevelUp;
import com.monstertamers.encounter.internal.domain.XpAward;
import com.monstertamers.encounter.internal.error.EncounterErrorCode;
import com.monstertamers.encounter.internal.integration.monster.MonsterClient;
import com.monstertamers.encounter.internal.integration.monster.request.GrantExperienceRequest;
import com.monstertamers.encounter.internal.integration.monster.response.ExperienceResultDto;
import com.monstertamers.web.error.ApiException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

@Slf4j
@Service
@RequiredArgsConstructor
public class XpRewardService {

    private static final int BASE_XP = 30;
    private static final int XP_PER_ENCOUNTER_ORDER = 10;
    private static final double DEFEAT_FACTOR = 0.25;

    private final MonsterClient monsterClient;

    public record XpGrant(List<XpAward> xp, List<LevelUp> levelUps) {
    }

    /** Every team monster gets XP; defeats give a reduced amount. Talent is applied by Monster Service. */
    public XpGrant grant(UUID accountId, Encounter encounter, BattleOutcome outcome, List<UUID> monsterIds) {
        int baseXp = baseXp(encounter, outcome);

        List<ExperienceResultDto> results;
        try {
            results = monsterClient.grantExperience(accountId, new GrantExperienceRequest(List.copyOf(monsterIds), baseXp));
        } catch (RestClientException exception) {
            log.warn("Granting experience failed for account {}", accountId, exception);
            throw new ApiException(EncounterErrorCode.BATTLE_MONSTERS_UNAVAILABLE);
        }

        List<XpAward> xp = results.stream()
                .map(r -> new XpAward(r.monsterId(), r.name(), r.xpGained()))
                .toList();
        List<LevelUp> levelUps = results.stream()
                .filter(r -> r.toLevel() > r.fromLevel())
                .map(r -> new LevelUp(r.monsterId(), r.name(), r.fromLevel(), r.toLevel(), r.pointsGained()))
                .toList();
        return new XpGrant(xp, levelUps);
    }

    static int baseXp(Encounter encounter, BattleOutcome outcome) {
        int base = BASE_XP + encounter.getOrder() * XP_PER_ENCOUNTER_ORDER;
        return outcome == BattleOutcome.victory ? base : (int) Math.round(base * DEFEAT_FACTOR);
    }
}
