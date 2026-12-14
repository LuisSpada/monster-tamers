package com.monstertamers.player.internal.application;

import com.monstertamers.player.internal.domain.Player;
import com.monstertamers.player.internal.error.PlayerErrorCode;
import com.monstertamers.player.internal.integration.client.encounter.EncounterClient;
import com.monstertamers.player.internal.integration.client.encounter.EncounterProgressSummaryDto;
import com.monstertamers.player.internal.integration.client.monster.MonsterClient;
import com.monstertamers.player.internal.integration.client.monster.MonsterSummaryDto;
import com.monstertamers.player.internal.web.dto.response.PlayerProgressResponse;
import com.monstertamers.web.error.ApiException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/**
 * Composes the player's overall progress from the data owned by the Monster and Encounter Services,
 * so the figures always come from the persisted state and never from the client.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayerProgressService {

    private final PlayerService playerService;
    private final MonsterClient monsterClient;
    private final EncounterClient encounterClient;

    public PlayerProgressResponse progressFor(UUID accountId) {

        Player player = playerService.createIfMissing(accountId);

        MonsterSummaryDto monsters;
        EncounterProgressSummaryDto encounters;
        try {
            monsters = monsterClient.summary(accountId);
            encounters = encounterClient.progressSummary(accountId);
        } catch (RestClientException exception) {
            log.warn("Player progress could not be composed for account {}", accountId, exception);
            throw new ApiException(PlayerErrorCode.PROGRESS_UNAVAILABLE);
        }

        if (monsters == null || encounters == null) {
            throw new ApiException(PlayerErrorCode.PROGRESS_UNAVAILABLE);
        }

        return new PlayerProgressResponse(
                player.getNickname(),
                monsters.collectionSize(),
                monsters.teamSize(),
                encounters.encountersCleared(),
                encounters.encountersTotal(),
                monsters.pendingPoints(),
                encounters.finalBossDefeated(),
                encounters.wins(),
                encounters.losses()
        );
    }
}
