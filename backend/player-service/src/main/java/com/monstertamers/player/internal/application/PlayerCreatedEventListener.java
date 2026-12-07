package com.monstertamers.player.internal.application;

import com.monstertamers.outbox.OutboxService;
import com.monstertamers.player.api.PlayerCreatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlayerCreatedEventListener {

    private final OutboxService outboxService;

    @EventListener
    public void onPlayerCreated(PlayerCreatedEvent event) {

        outboxService.enqueue(InitCollectionOutboxHandler.TYPE, event.accountId());
    }
}
