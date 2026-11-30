package com.monstertamers.player.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.monstertamers.player.internal.domain.Player;
import com.monstertamers.player.internal.integration.client.encounter.EncounterClient;
import com.monstertamers.player.internal.integration.client.encounter.EncounterProgressSummaryDto;
import com.monstertamers.player.internal.integration.client.monster.MonsterClient;
import com.monstertamers.player.internal.integration.client.monster.MonsterSummaryDto;
import com.monstertamers.player.internal.web.dto.response.PlayerProgressResponse;
import com.monstertamers.web.error.ApiException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientException;

@ExtendWith(MockitoExtension.class)
class PlayerProgressServiceTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");

    @Mock
    private PlayerService playerService;

    @Mock
    private MonsterClient monsterClient;

    @Mock
    private EncounterClient encounterClient;

    @InjectMocks
    private PlayerProgressService service;

    @Test
    void composesProgressFromPlayerMonsterAndEncounterData() {
        when(playerService.createIfMissing(ACCOUNT_ID)).thenReturn(player("Tamer-1234"));
        when(monsterClient.summary(ACCOUNT_ID)).thenReturn(new MonsterSummaryDto(8, 3, 2));
        when(encounterClient.progressSummary(ACCOUNT_ID))
                .thenReturn(new EncounterProgressSummaryDto(3, 5, 7, 2, false));

        PlayerProgressResponse progress = service.progressFor(ACCOUNT_ID);

        assertThat(progress).isEqualTo(new PlayerProgressResponse(
                "Tamer-1234", 8, 3, 3, 5, 2, false, 7, 2));
    }

    @Test
    void monsterServiceFailureBecomesBadGateway() {
        when(playerService.createIfMissing(ACCOUNT_ID)).thenReturn(player("Tamer-1234"));
        when(monsterClient.summary(ACCOUNT_ID)).thenThrow(new RestClientException("Monster Service is down"));

        assertThatThrownBy(() -> service.progressFor(ACCOUNT_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @Test
    void encounterServiceFailureBecomesBadGateway() {
        when(playerService.createIfMissing(ACCOUNT_ID)).thenReturn(player("Tamer-1234"));
        when(monsterClient.summary(ACCOUNT_ID)).thenReturn(new MonsterSummaryDto(3, 1, 0));
        when(encounterClient.progressSummary(ACCOUNT_ID)).thenThrow(new RestClientException("Encounter Service is down"));

        assertThatThrownBy(() -> service.progressFor(ACCOUNT_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    private Player player(String nickname) {
        Player player = new Player();
        player.setId(UUID.randomUUID());
        player.setAccountId(ACCOUNT_ID);
        player.setNickname(nickname);
        return player;
    }
}
