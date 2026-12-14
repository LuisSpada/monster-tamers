package com.monstertamers.simulator.internal.battle;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record BattleRequest(
        @NotNull
        @Valid
        EncounterInput encounter,

        @NotEmpty
        @Size(min = 1, max = 3)
        List<@NotNull @Valid MonsterInput> team
) {

    public static final String MONSTER_CLASS_PATTERN = "^(Fighter|Guardian|Shaman|Trickster)$";

    public record EncounterInput(
            @NotNull
            UUID id,

            @NotBlank
            @Size(max = 100)
            String name,

            boolean finalBoss,

            @NotEmpty
            @Size(min = 1, max = 10)
            List<@NotNull @Valid OpponentInput> opponents
    ) {
    }

    public record MonsterInput(
            @NotNull
            UUID id,

            @NotBlank
            @Size(max = 100)
            String name,

            @NotBlank
            @Pattern(regexp = MONSTER_CLASS_PATTERN)
            String monsterClass,

            @Min(1)
            int level,

            @NotNull
            @Valid
            StatsInput stats
    ) {
    }

    public record OpponentInput(
            @NotNull
            UUID id,

            @NotBlank
            @Size(max = 100)
            String name,

            @NotBlank
            @Pattern(regexp = MONSTER_CLASS_PATTERN)
            String monsterClass,

            @Min(1)
            int level
    ) {
    }

    public record StatsInput(
            @Min(1)
            int strength,

            @Min(1)
            int hp,

            @Min(1)
            @Max(100)
            int accuracy,

            @Min(1)
            int agility
    ) {
    }
}