package com.monstertamers.player.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.monstertamers.player.TestcontainersConfiguration;
import com.monstertamers.player.internal.application.PlayerService;
import com.monstertamers.player.internal.domain.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-at-least-32-bytes-long"
})
@Import(TestcontainersConfiguration.class)
class PlayerConcurrencyIntegrationTest {

    @Autowired
    private PlayerService playerService;

    @Autowired
    private PlayerRepository playerRepository;

    @Test
    @DisplayName("Concurrent createIfMissing calls for the same account return the same single player without errors")
    void concurrentCreateIfMissingIsIdempotent() throws Exception {
        UUID accountId = UUID.randomUUID();
        int threads = 4;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Player>> futures = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                    return playerService.createIfMissing(accountId);
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Player> results = new ArrayList<>();
            for (Future<Player> future : futures) {
                results.add(future.get(15, TimeUnit.SECONDS));
            }

            Set<UUID> playerIds = results.stream().map(Player::getId).collect(Collectors.toSet());
            assertThat(playerIds).hasSize(1);
        }

        assertThat(playerRepository.findByAccountId(accountId)).isPresent();
    }
}