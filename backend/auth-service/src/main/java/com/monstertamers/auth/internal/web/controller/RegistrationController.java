package com.monstertamers.auth.internal.web.controller;

import com.monstertamers.auth.internal.application.RegistrationService;
import com.monstertamers.auth.internal.web.constant.WebConstants;
import com.monstertamers.auth.internal.web.dto.request.ConfirmationRequest;
import com.monstertamers.auth.internal.web.dto.request.RegistrationRequest;
import com.monstertamers.auth.internal.web.dto.response.RegistrationResponse;
import com.monstertamers.contracts.audit.AuditOutcome;
import com.monstertamers.contracts.audit.SecurityAuditLogger;
import com.monstertamers.web.docs.PublicEndpoint;
import com.monstertamers.web.error.ApiException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Registration")
@RestController
@RequestMapping(WebConstants.BASE_PATH + "/registrations")
@RequiredArgsConstructor
public class RegistrationController {

    private final RegistrationService registrationService;

    @PublicEndpoint
    @PostMapping
    @Operation(summary = "Start registration, sends a confirmation code to the email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RegistrationResponse register(
            @Valid @RequestBody RegistrationRequest request,
            HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader(SecurityAuditLogger.CORRELATION_ID_HEADER);
        try {
            RegistrationResponse response = registrationService.register(request);
            SecurityAuditLogger.audit(
                    "registration",
                    AuditOutcome.SUCCESS,
                    request.email(),
                    httpRequest.getRequestURI(),
                    correlationId,
                    Map.of("status", 202)
            );
            return response;
        } catch (ApiException ex) {
            SecurityAuditLogger.audit(
                    "registration",
                    AuditOutcome.FAILURE,
                    request.email(),
                    httpRequest.getRequestURI(),
                    correlationId,
                    Map.of("status", ex.getStatusCode().value())
            );
            throw ex;
        }
    }

    @PublicEndpoint
    @PostMapping("/{registrationId}/confirmation")
    @Operation(summary = "Confirm registration with the code, creates the account")
    @ResponseStatus(HttpStatus.CREATED)
    public void confirm(
            @PathVariable UUID registrationId,
            @Valid @RequestBody ConfirmationRequest request,
            HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader(SecurityAuditLogger.CORRELATION_ID_HEADER);
        try {
            registrationService.confirm(registrationId, request);
            SecurityAuditLogger.audit(
                    "registration_confirm",
                    AuditOutcome.SUCCESS,
                    registrationId.toString(),
                    httpRequest.getRequestURI(),
                    correlationId,
                    Map.of("status", 201)
            );
        } catch (ApiException ex) {
            SecurityAuditLogger.audit(
                    "registration_confirm",
                    AuditOutcome.DENIED,
                    registrationId.toString(),
                    httpRequest.getRequestURI(),
                    correlationId,
                    Map.of("status", ex.getStatusCode().value())
            );
            throw ex;
        }
    }
}