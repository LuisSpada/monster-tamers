package com.monstertamers.monster.internal.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.monstertamers.monster.internal.application.TeamService;
import com.monstertamers.monster.internal.error.MonsterErrorCode;
import com.monstertamers.monster.internal.web.dto.request.SaveTeamRequest;
import com.monstertamers.monster.internal.web.dto.response.TeamDto;
import com.monstertamers.web.error.ApiException;
import com.monstertamers.web.error.GlobalExceptionHandler;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Request-level rules of PUT /api/monsters/team: 1 to 3 monsters, no empty slots, errors as Problem Details. */
class TeamRequestValidationTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");
    private static final UUID FIRST = UUID.fromString("44ed4dd1-6abd-4991-97cc-86bf95429a10");
    private static final UUID SECOND = UUID.fromString("729827c5-0848-4898-bd4a-959a6d49fb92");
    private static final UUID THIRD = UUID.fromString("10000000-0000-0000-0000-000000000003");
    private static final UUID FOURTH = UUID.fromString("10000000-0000-0000-0000-000000000004");

    private final TeamService teamService = mock(TeamService.class);

    private final MockMvcTester mvc = MockMvcTester.create(MockMvcBuilders
            .standaloneSetup(new TeamController(teamService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build());

    @BeforeEach
    void authenticate() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none").subject(ACCOUNT_ID.toString()).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("A team of one to three monsters is saved in the given order")
    void save_validTeam_isSavedInOrder() {
        // given
        List<UUID> ids = List.of(SECOND, FIRST, THIRD);
        when(teamService.save(any(), any())).thenReturn(TeamDto.builder().monsterIds(ids).build());

        // when
        MvcTestResult result = put(json(ids));

        // then
        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.monsterIds[0]").isEqualTo(SECOND.toString());
        verify(teamService).save(ACCOUNT_ID, new SaveTeamRequest(ids));
    }

    @Test
    @DisplayName("An empty team is rejected before it reaches the service")
    void save_emptyTeam_rejected() {
        MvcTestResult result = put("{\"monsterIds\":[]}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("common.validation_failed");
        verifyNoInteractions(teamService);
    }

    @Test
    @DisplayName("A team with more than three monsters is rejected")
    void save_fourMonsters_rejected() {
        MvcTestResult result = put(json(List.of(FIRST, SECOND, THIRD, FOURTH)));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("common.validation_failed");
        verifyNoInteractions(teamService);
    }

    @Test
    @DisplayName("A missing monster list is rejected")
    void save_missingList_rejected() {
        MvcTestResult result = put("{}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(teamService);
    }

    @Test
    @DisplayName("A slot without a monster is rejected")
    void save_nullSlot_rejected() {
        MvcTestResult result = put("{\"monsterIds\":[\"" + FIRST + "\",null]}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(teamService);
    }

    @Test
    @DisplayName("A duplicate or foreign monster is reported as 422 Problem Details")
    void save_ruleViolation_returnsUnprocessable() {
        // given
        when(teamService.save(any(), any())).thenThrow(new ApiException(MonsterErrorCode.TEAM_DUPLICATE_MONSTER));

        // when
        MvcTestResult result = put(json(List.of(FIRST, FIRST)));

        // then
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("team.duplicate_monster");
    }

    private MvcTestResult put(String body) {
        return mvc.put().uri("/api/monsters/team").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private String json(List<UUID> ids) {
        return "{\"monsterIds\":[" + String.join(",", ids.stream().map(id -> "\"" + id + "\"").toList()) + "]}";
    }
}
