package com.monstertamers.auth.internal.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.monstertamers.web.security.JwtDecoderFactory;
import com.monstertamers.web.security.JwtProperties;
import com.monstertamers.web.security.JwtSecurityAutoConfiguration;
import com.monstertamers.web.security.ServiceTokenInterceptor;
import com.monstertamers.web.security.ServiceTokenIssuer;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class RestPlayerClientTest {

    private static final String SECRET = "test-secret-at-least-32-bytes-long";

    @Test
    void createPlayer_postsAccountIdWithServiceTokenToPlayerService() {
        JwtProperties properties = new JwtProperties(SECRET);
        ServiceTokenInterceptor interceptor = new ServiceTokenInterceptor(
                new ServiceTokenIssuer(properties, "auth-service")
        );
        JwtDecoder decoder = JwtDecoderFactory.create(properties);

        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://player-service")
                .requestInterceptor(interceptor);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestPlayerClient client = new RestPlayerClient(builder.build());
        UUID accountId = UUID.randomUUID();

        server.expect(requestTo("http://player-service/internal/players"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
                    assertThat(authHeader).startsWith("Bearer ");
                    Jwt jwt = decoder.decode(authHeader.substring("Bearer ".length()));
                    assertThat(jwt.getSubject()).isEqualTo("auth-service");
                    assertThat(jwt.getClaimAsString("scope")).isEqualTo(JwtSecurityAutoConfiguration.INTERNAL_SCOPE);
                })
                .andExpect(content().json("""
                        {"accountId":"%s"}
                        """.formatted(accountId)))
                .andRespond(withSuccess());

        client.createPlayer(accountId);

        server.verify();
    }

    @Test
    void createPlayer_propagatesPlayerServiceFailure() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://player-service");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestPlayerClient client = new RestPlayerClient(builder.build());

        server.expect(requestTo("http://player-service/internal/players"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.createPlayer(UUID.randomUUID()))
                .isInstanceOf(RuntimeException.class);
    }
}
