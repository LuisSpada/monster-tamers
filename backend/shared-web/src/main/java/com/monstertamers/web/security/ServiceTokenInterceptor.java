package com.monstertamers.web.security;

import java.io.IOException;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/** Attaches a freshly minted service JWT as a Bearer token on outgoing internal HTTP requests. */
public class ServiceTokenInterceptor implements ClientHttpRequestInterceptor {

    private final ServiceTokenIssuer tokenIssuer;

    public ServiceTokenInterceptor(ServiceTokenIssuer tokenIssuer) {
        this.tokenIssuer = tokenIssuer;
    }

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        request.getHeaders().setBearerAuth(tokenIssuer.issue());
        return execution.execute(request, body);
    }
}