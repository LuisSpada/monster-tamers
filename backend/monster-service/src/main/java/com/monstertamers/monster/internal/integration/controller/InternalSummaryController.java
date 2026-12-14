package com.monstertamers.monster.internal.integration.controller;

import com.monstertamers.monster.internal.application.MonsterSummaryService;
import com.monstertamers.monster.internal.integration.dto.MonsterSummaryDto;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/accounts/{accountId}/summary")
public class InternalSummaryController {

    private final MonsterSummaryService monsterSummaryService;

    @GetMapping
    @Operation(summary = "Summarize an account's collection, team and pending stat points")
    public MonsterSummaryDto summary(@PathVariable UUID accountId) {
        return monsterSummaryService.summarize(accountId);
    }
}
