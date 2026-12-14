package com.monstertamers.monster.internal.integration.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.monstertamers.monster.internal.application.MonsterService;
import com.monstertamers.monster.internal.integration.dto.GrantExperienceRequest;
import com.monstertamers.web.error.GlobalExceptionHandler;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class InternalExperienceControllerTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");
    private static final UUID M1 = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID M2 = UUID.fromString("10000000-0000-0000-0000-000000000002");
    private static final UUID M3 = UUID.fromString("10000000-0000-0000-0000-000000000003");
    private static final UUID M4 = UUID.fromString("10000000-0000-0000-0000-000000000004");

    private final MonsterService monsterService = mock(MonsterService.class);

    private final MockMvcTester mvc = MockMvcTester.create(MockMvcBuilders
            .standaloneSetup(new InternalExperienceController(monsterService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build());

    @Test
    void grantExperience_acceptsValidRequest() {
        when(monsterService.grantExperience(eq(ACCOUNT_ID), any())).thenReturn(List.of());

        MvcTestResult result = post("""
                {"monsterIds": ["%s", "%s"], "baseXp": 50}
                """.formatted(M1, M2));

        assertThat(result).hasStatus(HttpStatus.OK);
        verify(monsterService).grantExperience(ACCOUNT_ID, new GrantExperienceRequest(List.of(M1, M2), 50));
    }

    @Test
    void grantExperience_rejectsMoreThanThreeMonsters() {
        MvcTestResult result = post("""
                {"monsterIds": ["%s", "%s", "%s", "%s"], "baseXp": 50}
                """.formatted(M1, M2, M3, M4));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("common.validation_failed");
        verifyNoInteractions(monsterService);
    }

    @Test
    void grantExperience_rejectsNegativeBaseXp() {
        MvcTestResult result = post("""
                {"monsterIds": ["%s"], "baseXp": -1}
                """.formatted(M1));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(monsterService);
    }

    @Test
    void grantExperience_rejectsExcessiveBaseXp() {
        MvcTestResult result = post("""
                {"monsterIds": ["%s"], "baseXp": 100001}
                """.formatted(M1));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(monsterService);
    }

    private MvcTestResult post(String body) {
        return mvc.post()
                .uri("/internal/accounts/{accountId}/monsters/experience", ACCOUNT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }
}