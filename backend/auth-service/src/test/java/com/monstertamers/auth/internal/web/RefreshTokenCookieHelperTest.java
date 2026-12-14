package com.monstertamers.auth.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.monstertamers.auth.config.RefreshTokenProperties;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RefreshTokenCookieHelperTest {

    private final RefreshTokenCookieHelper helper = new RefreshTokenCookieHelper(
            new RefreshTokenProperties(
                    Duration.ofDays(30),
                    new RefreshTokenProperties.Cookie("refresh_token", "/api/auth", true, "Strict")
            )
    );

    @Test
    void extractToken_acceptsValidBase64UrlToken() {
        String validToken = "AbCdEf0123456789_-AbCdEf0123456789_-AbCdEf0";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("refresh_token", validToken));

        assertThat(helper.extractToken(request)).contains(validToken);
    }

    @Test
    void extractToken_rejectsOversizedCookie() {
        String oversized = "a".repeat(129);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("refresh_token", oversized));

        assertThat(helper.extractToken(request)).isEmpty();
    }

    @Test
    void extractToken_rejectsInvalidCharacters() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("refresh_token", "validPrefix_123456;evil=1"));

        assertThat(helper.extractToken(request)).isEmpty();
    }

    @Test
    void extractToken_rejectsTooShortCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("refresh_token", "short"));

        assertThat(helper.extractToken(request)).isEmpty();
    }
}