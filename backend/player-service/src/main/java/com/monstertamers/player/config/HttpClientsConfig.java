package com.monstertamers.player.config;

import com.monstertamers.player.internal.integration.client.encounter.EncounterClient;
import com.monstertamers.player.internal.integration.client.monster.MonsterClient;
import com.monstertamers.web.security.ServiceTokenInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.ImportHttpServices;

@Configuration
@ImportHttpServices(group = "monster", types = MonsterClient.class)
@ImportHttpServices(group = "encounter", types = EncounterClient.class)
public class HttpClientsConfig {

    @Bean
    RestClientHttpServiceGroupConfigurer internalClientsConfigurer(
            ServiceTokenInterceptor serviceTokenInterceptor
    ) {
        return groups -> groups
                .filterByName("monster", "encounter")
                .forEachClient((group, builder) -> builder.requestInterceptor(serviceTokenInterceptor));
    }
}