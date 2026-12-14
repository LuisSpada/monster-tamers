package com.monstertamers.encounter.internal.web.dto.response;

/** Account-level encounter figures used by the Player Service to compose the player's progress. */
public record ProgressSummaryDto(
        int encountersCleared,
        int encountersTotal,
        int wins,
        int losses,
        boolean finalBossDefeated
) {
}
