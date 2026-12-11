package com.monstertamers.encounter.config;

import com.monstertamers.encounter.internal.integration.monster.MonsterClient;
import com.monstertamers.encounter.internal.integration.simulator.SimulatorClient;
import com.monstertamers.web.resilience.ResilientClientInterceptor;
import com.monstertamers.web.security.ServiceTokenInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.registry.ImportHttpServices;

@Configuration
@ImportHttpServices(
        group = "monster",
        types = MonsterClient.class
)
@ImportHttpServices(
        group = "simulator",
        types = SimulatorClient.class
)
public class HttpClientsConfig {

    @Bean
    RestClientHttpServiceGroupConfigurer internalClientsConfigurer(
            ServiceTokenInterceptor serviceTokenInterceptor
    ) {
        ResilientClientInterceptor monsterResilience =
                ResilientClientInterceptor.forService("monster-service");
        ResilientClientInterceptor simulatorResilience =
                ResilientClientInterceptor.forService("simulator-service");

        return groups -> {
            groups.filterByName("monster")
                    .forEachClient((group, builder) -> builder
                            .requestInterceptor(serviceTokenInterceptor)
                            .requestInterceptor(monsterResilience));
            groups.filterByName("simulator")
                    .forEachClient((group, builder) -> builder
                            .requestInterceptor(serviceTokenInterceptor)
                            .requestInterceptor(simulatorResilience));
        };
    }
}