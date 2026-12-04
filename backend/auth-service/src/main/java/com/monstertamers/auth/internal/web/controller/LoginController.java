package com.monstertamers.auth.internal.web.controller;

import com.monstertamers.auth.internal.application.AuthTokens;
import com.monstertamers.auth.internal.application.LoginService;
import com.monstertamers.auth.internal.web.RefreshTokenCookieHelper;
import com.monstertamers.auth.internal.web.constant.WebConstants;
import com.monstertamers.auth.internal.web.dto.request.LoginRequest;
import com.monstertamers.auth.internal.web.dto.response.LoginResponse;
import com.monstertamers.web.docs.PublicEndpoint;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Login")
@RestController
@RequestMapping(WebConstants.BASE_PATH + "/login")
@RequiredArgsConstructor
public class LoginController {

    private final LoginService loginService;
    private final RefreshTokenCookieHelper cookieHelper;

    @PublicEndpoint
    @PostMapping
    @Operation(summary = "Log in with email and password, returns an access token and sets a refresh cookie")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthTokens tokens = loginService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieHelper.createCookie(tokens.refreshToken()).toString())
                .body(new LoginResponse(tokens.accessToken()));
    }
}