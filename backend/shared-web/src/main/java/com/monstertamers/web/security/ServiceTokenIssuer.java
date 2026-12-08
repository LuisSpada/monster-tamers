package com.monstertamers.web.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Mints short-lived HS256 service JWTs for calling /internal/** endpoints. */
public class ServiceTokenIssuer {

    private static final int MIN_SECRET_BYTES = 32;
    static final Duration DEFAULT_TTL = Duration.ofSeconds(60);

    private final JwtEncoder jwtEncoder;
    private final String serviceName;
    private final Duration tokenTtl;
    private final Clock clock;

    public ServiceTokenIssuer(JwtProperties properties, String serviceName) {
        this(properties, serviceName, DEFAULT_TTL, Clock.systemUTC());
    }

    ServiceTokenIssuer(JwtProperties properties, String serviceName, Duration tokenTtl, Clock clock) {
        if (serviceName == null || serviceName.isBlank()) {
            throw new IllegalStateException("spring.application.name must be set to issue service tokens");
        }
        this.jwtEncoder = createEncoder(properties);
        this.serviceName = serviceName;
        this.tokenTtl = tokenTtl;
        this.clock = clock;
    }

    public String issue() {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(serviceName)
                .claim("scope", JwtSecurityAutoConfiguration.INTERNAL_SCOPE)
                .issuedAt(now)
                .expiresAt(now.plus(tokenTtl))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static JwtEncoder createEncoder(JwtProperties properties) {
        String configuredSecret = properties.secret();
        if (configuredSecret == null || configuredSecret.isBlank()) {
            throw new IllegalStateException("app.jwt.secret is not set: provide JWT_SECRET");
        }
        byte[] secretBytes = configuredSecret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("app.jwt.secret must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        SecretKey secretKey = new SecretKeySpec(secretBytes, "HmacSHA256");
        return NimbusJwtEncoder.withSecretKey(secretKey).build();
    }
}