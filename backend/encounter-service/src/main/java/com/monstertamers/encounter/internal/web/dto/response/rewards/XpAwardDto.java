package com.monstertamers.encounter.internal.web.dto.response.rewards;

import java.util.UUID;
import lombok.Builder;

@Builder
public record XpAwardDto(UUID monsterId, String name, int xpGained) {
}
