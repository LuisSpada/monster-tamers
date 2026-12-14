package com.monstertamers.encounter.internal.application.battle.rewards;

import com.monstertamers.encounter.internal.domain.BattleOutcome;
import com.monstertamers.encounter.internal.domain.BattleRewards;
import com.monstertamers.encounter.internal.domain.Encounter;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BattleRewardService {

    private final EggRewardService eggRewardService;
    private final XpRewardService xpRewardService;

    public BattleRewards grant(UUID accountId, Encounter encounter, BattleOutcome outcome, List<UUID> teamMonsterIds) {

        BattleRewards rewards = new BattleRewards();

        XpRewardService.XpGrant xpGrant = xpRewardService.grant(accountId, encounter, outcome, teamMonsterIds);
        rewards.setXp(xpGrant.xp());
        rewards.setLevelUps(xpGrant.levelUps());

        rewards.setEgg(eggRewardService.grant(accountId, encounter, outcome));

        return rewards;
    }
}
