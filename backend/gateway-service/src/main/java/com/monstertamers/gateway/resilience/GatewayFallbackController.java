package com.monstertamers.gateway.resilience;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GatewayFallbackController {

    private static final URI PROBLEM_TYPE = URI.create("urn:monster-tamers:error:service-unavailable");

    @RequestMapping("/fallback/{service}")
    public ResponseEntity<ProblemDetail> fallback() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "The requested service is temporarily unavailable. Please try again shortly."
        );
        problem.setType(PROBLEM_TYPE);
        problem.setTitle("Service Unavailable");
        problem.setProperty("code", "SERVICE_UNAVAILABLE");

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}