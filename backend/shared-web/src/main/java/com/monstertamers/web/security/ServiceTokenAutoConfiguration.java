package com.monstertamers.web.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Provides a service-token issuer and HTTP interceptor to services that call /internal/** endpoints. */
@AutoConfiguration
@ConditionalOnClass(NimbusJwtEncoder.class)
@ConditionalOnProperty({"app.jwt.secret", "spring.application.name"})
@EnableConfigurationProperties(JwtProperties.class)
public class ServiceTokenAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ServiceTokenIssuer serviceTokenIssuer(
            JwtProperties properties,
            @Value("${spring.application.name}") String serviceName
    ) {
        return new ServiceTokenIssuer(properties, serviceName);
    }

    @Bean
    @ConditionalOnMissingBean
    ServiceTokenInterceptor serviceTokenInterceptor(ServiceTokenIssuer tokenIssuer) {
        return new ServiceTokenInterceptor(tokenIssuer);
    }
}