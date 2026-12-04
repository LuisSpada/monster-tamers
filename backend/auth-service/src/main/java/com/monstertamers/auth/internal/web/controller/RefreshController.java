package com.monstertamers.auth.internal.web.controller;

import com.monstertamers.auth.internal.application.AuthTokens;
import com.monstertamers.auth.internal.application.RefreshTokenService;
import com.monstertamers.auth.internal.web.RefreshTokenCookieHelper;
import com.monstertamers.auth.internal.web.constant.WebConstants;
import com.monstertamers.auth.internal.web.dto.response.LoginResponse;
import com.monstertamers.web.docs.PublicEndpoint;
import com.monstertamers.web.error.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Session")
@RestController
@RequestMapping(WebConstants.BASE_PATH + "/refresh")
@RequiredArgsConstructor
public class RefreshController {

    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenCookieHelper cookieHelper;

    @PublicEndpoint
    @PostMapping
    @Operation(summary = "Rotate the refresh cookie and issue a new access token")
    public ResponseEntity<LoginResponse> refresh(
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        String rawToken = cookieHelper.extractToken(request).orElse(null);
        try {
            AuthTokens tokens = refreshTokenService.refresh(rawToken);
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, cookieHelper.createCookie(tokens.refreshToken()).toString())
                    .body(new LoginResponse(tokens.accessToken()));
        } catch (ApiException ex) {
            response.addHeader(HttpHeaders.SET_COOKIE, cookieHelper.clearCookie().toString());
            throw ex;
        }
    }
}