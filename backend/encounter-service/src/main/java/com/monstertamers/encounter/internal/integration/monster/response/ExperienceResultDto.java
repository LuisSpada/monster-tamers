package com.monstertamers.encounter.internal.integration.monster.response;

import java.util.UUID;

public record ExperienceResultDto(
        UUID monsterId,
        String name,
        int xpGained,
        int fromLevel,
        int toLevel,
        int pointsGained
) {
}
