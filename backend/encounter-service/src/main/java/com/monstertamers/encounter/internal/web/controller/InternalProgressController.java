package com.monstertamers.encounter.internal.web.controller;

import com.monstertamers.encounter.internal.application.AccountProgressSummaryService;
import com.monstertamers.encounter.internal.web.dto.response.ProgressSummaryDto;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/accounts/{accountId}/progress-summary")
public class InternalProgressController {

    private final AccountProgressSummaryService summaryService;

    @GetMapping
    @Operation(summary = "Summarize an account's encounter progress and battle record")
    public ProgressSummaryDto summary(@PathVariable UUID accountId) {
        return summaryService.summarize(accountId);
    }
}
