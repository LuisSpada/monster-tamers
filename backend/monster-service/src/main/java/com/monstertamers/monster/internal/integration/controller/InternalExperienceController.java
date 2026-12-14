package com.monstertamers.monster.internal.integration.controller;

import com.monstertamers.monster.internal.application.MonsterService;
import com.monstertamers.monster.internal.integration.dto.ExperienceResultDto;
import com.monstertamers.monster.internal.integration.dto.GrantExperienceRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/accounts")
public class InternalExperienceController {

    private final MonsterService monsterService;

    @PostMapping("/{accountId}/monsters/experience")
    public List<ExperienceResultDto> grantExperience(
            @PathVariable UUID accountId,
            @Valid @RequestBody GrantExperienceRequest request
    ) {
        return monsterService.grantExperience(accountId, request);
    }
}
