package com.monstertamers.monster.internal.integration.dto;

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
