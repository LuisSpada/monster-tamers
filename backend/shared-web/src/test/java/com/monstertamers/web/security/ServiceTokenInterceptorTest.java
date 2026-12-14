package com.monstertamers.web.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ServiceTokenInterceptorTest {

    private static final String SECRET = "test-secret-at-least-32-bytes-long";

    @Test
    @DisplayName("Attaches Authorization Bearer header with a valid internal service JWT")
    void intercept_attachesBearerServiceToken() {
        JwtProperties properties = new JwtProperties(SECRET);
        ServiceTokenIssuer issuer = new ServiceTokenIssuer(properties, "encounter-service");
        ServiceTokenInterceptor interceptor = new ServiceTokenInterceptor(issuer);
        JwtDecoder decoder = JwtDecoderFactory.create(properties);

        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://monster-service")
                .requestInterceptor(interceptor);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient client = builder.build();

        server.expect(requestTo("http://monster-service/internal/ping"))
                .andExpect(request -> {
                    String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
                    assertThat(authHeader).startsWith("Bearer ");
                    Jwt jwt = decoder.decode(authHeader.substring("Bearer ".length()));
                    assertThat(jwt.getSubject()).isEqualTo("encounter-service");
                    assertThat(jwt.getClaimAsString("scope")).isEqualTo(JwtSecurityAutoConfiguration.INTERNAL_SCOPE);
                })
                .andRespond(withSuccess());

        client.get().uri("/internal/ping").retrieve().toBodilessEntity();

        server.verify();
    }

    @Test
    @DisplayName("Auto-configuration registers beans when secret and application name are set")
    void autoConfiguration_registersBeansWhenConfigured() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ServiceTokenAutoConfiguration.class))
                .withPropertyValues(
                        "app.jwt.secret=" + SECRET,
                        "spring.application.name=player-service"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ServiceTokenIssuer.class);
                    assertThat(context).hasSingleBean(ServiceTokenInterceptor.class);
                });
    }

    @Test
    @DisplayName("Auto-configuration backs off when spring.application.name is missing")
    void autoConfiguration_backsOffWithoutApplicationName() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ServiceTokenAutoConfiguration.class))
                .withPropertyValues("app.jwt.secret=" + SECRET)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(ServiceTokenIssuer.class);
                    assertThat(context).doesNotHaveBean(ServiceTokenInterceptor.class);
                });
    }
}