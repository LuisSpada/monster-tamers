package com.monstertamers.monster.internal.integration.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/** {@code baseXp} is before the per-monster Talent multiplier, which Monster Service applies. */
public record GrantExperienceRequest(
        @NotEmpty List<@NotNull UUID> monsterIds,
        @Min(0) int baseXp
) {
}
