package com.monstertamers.encounter.internal.web.dto.response.rewards;

import java.util.List;
import lombok.Builder;

@Builder
public record BattleRewardsDto(EggDto egg, List<XpAwardDto> xp, List<LevelUpDto> levelUps) {
}
