package com.monstertamers.monster.internal.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.monstertamers.monster.internal.application.MonsterService;
import com.monstertamers.monster.internal.domain.MonsterClass;
import com.monstertamers.monster.internal.error.MonsterErrorCode;
import com.monstertamers.monster.internal.web.dto.response.MonsterDto;
import com.monstertamers.monster.internal.web.dto.response.ProgressDto;
import com.monstertamers.monster.internal.web.dto.response.SkillDto;
import com.monstertamers.monster.internal.web.dto.response.StatsDto;
import com.monstertamers.monster.internal.web.dto.response.TraitDto;
import com.monstertamers.web.error.ApiException;
import com.monstertamers.web.error.GlobalExceptionHandler;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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

class MonsterControllerTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("32923c1a-e469-4014-b957-3e56f88a9a10");
    private static final UUID OTHER_ACCOUNT_ID = UUID.fromString("7b0f6c1e-5a56-4c0f-8a39-0b1f6f3f2a11");
    private static final UUID MONSTER_ID = UUID.fromString("44ed4dd1-6abd-4991-97cc-86bf95429a10");

    private final MonsterService monsterService = mock(MonsterService.class);

    private final MockMvcTester mvc = MockMvcTester.create(MockMvcBuilders
            .standaloneSetup(new MonsterController(monsterService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build());

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("An owned monster is returned with everything the details page needs")
    void get_ownedMonster_returnsDetails() {
        // given
        authenticateAs(ACCOUNT_ID);
        when(monsterService.findById(MONSTER_ID, ACCOUNT_ID)).thenReturn(foxDto());

        // when
        MvcTestResult result = mvc.get().uri("/api/monsters/{id}", MONSTER_ID).exchange();

        // then
        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.id").isEqualTo(MONSTER_ID.toString());
        assertThat(result).bodyJson().extractingPath("$.name").isEqualTo("Fierce Fox");
        assertThat(result).bodyJson().extractingPath("$.talent").isEqualTo(112);
        assertThat(result).bodyJson().extractingPath("$.level").isEqualTo(4);
        assertThat(result).bodyJson().extractingPath("$.xpToNext").isEqualTo(400);
        assertThat(result).bodyJson().extractingPath("$.pendingPoints").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.stats.hp").isEqualTo(104);
        assertThat(result).bodyJson().extractingPath("$.skill.name").isEqualTo("Vampiric Strike");
    }

    @Test
    @DisplayName("The account comes only from the JWT subject, never from the request")
    void get_accountComesOnlyFromJwtSubject() {
        // given
        authenticateAs(OTHER_ACCOUNT_ID);
        when(monsterService.findById(MONSTER_ID, OTHER_ACCOUNT_ID)).thenThrow(new ApiException(MonsterErrorCode.MONSTER_NOT_FOUND));

        // when: the request tries to claim another account through a query parameter and a header
        MvcTestResult result = mvc.get()
                .uri("/api/monsters/{id}?accountId={accountId}", MONSTER_ID, ACCOUNT_ID)
                .header("X-Account-Id", ACCOUNT_ID.toString())
                .exchange();

        // then
        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        verify(monsterService).findById(MONSTER_ID, OTHER_ACCOUNT_ID);
        verify(monsterService, never()).findById(MONSTER_ID, ACCOUNT_ID);
    }

    @Test
    @DisplayName("An unknown or foreign monster returns a 404 Problem Details response")
    void get_notFound_returnsProblemDetails() {
        // given
        authenticateAs(ACCOUNT_ID);
        when(monsterService.findById(MONSTER_ID, ACCOUNT_ID)).thenThrow(new ApiException(MonsterErrorCode.MONSTER_NOT_FOUND));

        // when
        MvcTestResult result = mvc.get().uri("/api/monsters/{id}", MONSTER_ID).exchange();

        // then
        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("monster.not_found");
    }

    @Test
    @DisplayName("A malformed monster id returns a 400 Problem Details response")
    void get_malformedId_returnsBadRequest() {
        // given
        authenticateAs(ACCOUNT_ID);

        // when
        MvcTestResult result = mvc.get().uri("/api/monsters/not-a-uuid").exchange();

        // then
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @DisplayName("The collection is loaded for the account of the JWT")
    void list_usesJwtSubject() {
        // given
        authenticateAs(ACCOUNT_ID);
        when(monsterService.findAll(ACCOUNT_ID)).thenReturn(List.of(foxDto()));

        // when
        MvcTestResult result = mvc.get().uri("/api/monsters").exchange();

        // then
        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$[0].id").isEqualTo(MONSTER_ID.toString());
    }

    private void authenticateAs(UUID accountId) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(accountId.toString())
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private MonsterDto foxDto() {
        return MonsterDto.builder()
                .id(MONSTER_ID)
                .name("Fierce Fox")
                .monsterClass(MonsterClass.FIGHTER)
                .avatarVariant(0)
                .obtainedAt(Instant.parse("2026-10-20T09:00:00Z"))
                .talent(112)
                .skill(SkillDto.builder().name("Vampiric Strike").description("A strong attack.").build())
                .trait(TraitDto.builder().name("Hot-headed").description("Hits harder.").build())
                .progress(ProgressDto.builder().level(4).xp(210).xpToNext(400).pendingPoints(1).build())
                .stats(StatsDto.builder().strength(16).hp(104).accuracy(61).agility(41).build())
                .upgrades(List.of())
                .build();
    }
}
