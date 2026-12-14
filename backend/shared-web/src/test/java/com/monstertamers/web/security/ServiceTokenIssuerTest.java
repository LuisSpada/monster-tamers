package com.monstertamers.web.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class ServiceTokenIssuerTest {

    private static final String SECRET = "test-secret-at-least-32-bytes-long";

    @Test
    @DisplayName("Issues a valid HS256 JWT with service name as subject, internal scope, and 60s TTL")
    void issue_mintsValidServiceJwt() {
        JwtProperties properties = new JwtProperties(SECRET);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
        ServiceTokenIssuer issuer = new ServiceTokenIssuer(properties, "auth-service", Duration.ofSeconds(60), fixedClock);
        JwtDecoder decoder = JwtDecoderFactory.create(properties);

        String tokenValue = issuer.issue();
        Jwt jwt = decoder.decode(tokenValue);

        assertThat(jwt.getSubject()).isEqualTo("auth-service");
        assertThat(jwt.getClaimAsString("scope")).isEqualTo(JwtSecurityAutoConfiguration.INTERNAL_SCOPE);
        assertThat(jwt.getIssuedAt()).isEqualTo(now);
        assertThat(jwt.getExpiresAt()).isEqualTo(now.plusSeconds(60));
    }

    @Test
    @DisplayName("Rejects blank service name")
    void blankServiceName_isRejected() {
        JwtProperties properties = new JwtProperties(SECRET);

        assertThatThrownBy(() -> new ServiceTokenIssuer(properties, " "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.application.name");
    }

    @Test
    @DisplayName("Rejects secrets shorter than 32 bytes")
    void shortSecret_isRejected() {
        JwtProperties properties = new JwtProperties("too-short");

        assertThatThrownBy(() -> new ServiceTokenIssuer(properties, "auth-service"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }
}