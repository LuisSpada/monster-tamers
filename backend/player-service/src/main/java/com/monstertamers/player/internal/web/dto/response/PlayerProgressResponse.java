package com.monstertamers.player.internal.web.dto.response;

public record PlayerProgressResponse(
        String playerName,
        int collectionSize,
        int teamSize,
        int encountersCleared,
        int encountersTotal,
        int pendingPoints,
        boolean finalBossDefeated,
        int wins,
        int losses
) {
}
