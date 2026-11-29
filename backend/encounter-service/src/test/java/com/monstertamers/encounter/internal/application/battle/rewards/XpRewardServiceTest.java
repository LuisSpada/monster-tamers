// -> backend/encounter-service/src/test/java/com/monstertamers/encounter/internal/application/battle/rewards/XpRewardServiceTest.java
package com.monstertamers.encounter.internal.application.battle.rewards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.monstertamers.encounter.internal.domain.BattleOutcome;
import com.monstertamers.encounter.internal.domain.Encounter;
import com.monstertamers.encounter.internal.integration.monster.MonsterClient;
import com.monstertamers.encounter.internal.integration.monster.request.GrantExperienceRequest;
import com.monstertamers.encounter.internal.integration.monster.response.ExperienceResultDto;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class XpRewardServiceTest {

    private final MonsterClient client = mock(MonsterClient.class);
    private final XpRewardService service = new XpRewardService(client);
    private final UUID account = UUID.randomUUID();
    private final UUID monsterId = UUID.randomUUID();

    private Encounter encounter(int order) {
        Encounter e = mock(Encounter.class);
        when(e.getOrder()).thenReturn(order);
        return e;
    }

    @Test
    void victoryGrantsFullBaseXpAndReportsLevelUps() {
        when(client.grantExperience(eq(account), any())).thenReturn(
                List.of(new ExperienceResultDto(monsterId, "Fox", 56, 1, 2, 1)));

        var grant = service.grant(account, encounter(2), BattleOutcome.victory, List.of(monsterId));

        ArgumentCaptor<GrantExperienceRequest> captor = ArgumentCaptor.forClass(GrantExperienceRequest.class);
        verify(client).grantExperience(eq(account), captor.capture());
        assertThat(captor.getValue().baseXp()).isEqualTo(50);
        assertThat(grant.xp()).hasSize(1);
        assertThat(grant.levelUps()).hasSize(1);
        assertThat(grant.levelUps().get(0).toLevel()).isEqualTo(2);
    }

    @Test
    void defeatGrantsQuarterXpAndNoLevelUpWhenLevelUnchanged() {
        when(client.grantExperience(eq(account), any())).thenReturn(
                List.of(new ExperienceResultDto(monsterId, "Fox", 13, 3, 3, 0)));

        var grant = service.grant(account, encounter(2), BattleOutcome.defeat, List.of(monsterId));

        ArgumentCaptor<GrantExperienceRequest> captor = ArgumentCaptor.forClass(GrantExperienceRequest.class);
        verify(client).grantExperience(eq(account), captor.capture());
        assertThat(captor.getValue().baseXp()).isEqualTo(13); // round(50 * 0.25)
        assertThat(grant.levelUps()).isEmpty();
    }
}
