package com.monstertamers.auth.internal.web;

import com.monstertamers.auth.config.RefreshTokenProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RefreshTokenCookieHelper {

    private static final Pattern SAFE_TOKEN_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{16,128}$");

    private final RefreshTokenProperties properties;

    public ResponseCookie createCookie(String rawToken) {
        RefreshTokenProperties.Cookie cookie = properties.cookie();
        return ResponseCookie.from(cookie.name(), rawToken)
                .httpOnly(true)
                .secure(cookie.secure())
                .path(cookie.path())
                .sameSite(cookie.sameSite())
                .maxAge(properties.ttl())
                .build();
    }

    public ResponseCookie clearCookie() {
        RefreshTokenProperties.Cookie cookie = properties.cookie();
        return ResponseCookie.from(cookie.name(), "")
                .httpOnly(true)
                .secure(cookie.secure())
                .path(cookie.path())
                .sameSite(cookie.sameSite())
                .maxAge(Duration.ZERO)
                .build();
    }

    public Optional<String> extractToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        String cookieName = properties.cookie().name();
        return Arrays.stream(cookies)
                .filter(c -> cookieName.equals(c.getName()))
                .map(Cookie::getValue)
                .filter(v -> v != null && SAFE_TOKEN_PATTERN.matcher(v).matches())
                .findFirst();
    }
}