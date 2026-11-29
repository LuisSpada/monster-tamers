package com.monstertamers.encounter.internal.web.dto.response.rewards;

import java.util.UUID;
import lombok.Builder;

@Builder
public record LevelUpDto(UUID monsterId, String name, int fromLevel, int toLevel, int pointsGained) {
}
