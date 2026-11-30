package com.monstertamers.player.internal.integration.client.encounter;

public record EncounterProgressSummaryDto(
        int encountersCleared,
        int encountersTotal,
        int wins,
        int losses,
        boolean finalBossDefeated
) {
}
