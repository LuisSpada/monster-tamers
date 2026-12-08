package com.monstertamers.player.internal.application;

import com.monstertamers.outbox.OutboxHandler;
import com.monstertamers.player.internal.integration.client.monster.MonsterClient;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InitCollectionOutboxHandler implements OutboxHandler<UUID> {

    public static final String TYPE = "INIT_COLLECTION";

    private final MonsterClient monsterClient;

    @Override
    public String type() {

        return TYPE;
    }

    @Override
    public Class<UUID> payloadType() {

        return UUID.class;
    }

    @Override
    public void handle(UUID accountId) {

        monsterClient.initCollection(accountId);
    }
}
