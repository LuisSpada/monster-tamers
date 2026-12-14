package com.monstertamers.monster.internal.error;

import com.monstertamers.web.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor
public enum MonsterErrorCode implements ErrorCode {

    MONSTER_NOT_FOUND(
        "monster.not_found",
        HttpStatus.NOT_FOUND,
        "Monster not found"
    ),
    SPECIES_NOT_FOUND(
        "species.not_found",
        HttpStatus.NOT_FOUND,
        "Monster species not found"
    ),
    NO_STAT_POINTS(
        "monster.no_stat_points",
        HttpStatus.CONFLICT,
        "This monster has no unspent stat points"
    ),
    STAT_AT_MAX(
        "monster.stat_at_max",
        HttpStatus.CONFLICT,
        "This stat is already at its maximum value"
    ),
    TEAM_DUPLICATE_MONSTER(
        "team.duplicate_monster",
        HttpStatus.UNPROCESSABLE_CONTENT,
        "A monster can only appear once in a team"
    ),

    TEAM_MONSTER_NOT_OWNED(
        "team.monster_not_owned",
        HttpStatus.UNPROCESSABLE_CONTENT,
        "Team contains a monster that is not in your collection"
    );

    private final String code;
    private final HttpStatus status;
    private final String messageTemplate;
}
