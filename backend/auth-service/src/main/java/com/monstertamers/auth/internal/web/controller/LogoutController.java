package com.monstertamers.auth.internal.web.controller;

import com.monstertamers.auth.internal.application.RefreshTokenService;
import com.monstertamers.auth.internal.web.RefreshTokenCookieHelper;
import com.monstertamers.auth.internal.web.constant.WebConstants;
import com.monstertamers.contracts.audit.AuditOutcome;
import com.monstertamers.contracts.audit.SecurityAuditLogger;
import com.monstertamers.web.docs.PublicEndpoint;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Session")
@RestController
@RequestMapping(WebConstants.BASE_PATH + "/logout")
@RequiredArgsConstructor
public class LogoutController {

    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenCookieHelper cookieHelper;

    @PublicEndpoint
    @PostMapping
    @Operation(summary = "Revoke the current refresh session and clear the refresh cookie")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String correlationId = request.getHeader(SecurityAuditLogger.CORRELATION_ID_HEADER);
        cookieHelper.extractToken(request).ifPresent(refreshTokenService::revoke);
        SecurityAuditLogger.audit(
                "logout",
                AuditOutcome.SUCCESS,
                "-",
                request.getRequestURI(),
                correlationId,
                Map.of("status", 204)
        );
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookieHelper.clearCookie().toString())
                .build();
    }
}