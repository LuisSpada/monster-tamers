package com.monstertamers.player.internal.integration.client.encounter;

import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange("/internal/accounts")
public interface EncounterClient {

    @GetExchange("/{accountId}/progress-summary")
    EncounterProgressSummaryDto progressSummary(@PathVariable UUID accountId);
}
