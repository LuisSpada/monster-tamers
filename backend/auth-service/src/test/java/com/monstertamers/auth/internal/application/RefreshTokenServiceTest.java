package com.monstertamers.auth.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.monstertamers.auth.config.RefreshTokenProperties;
import com.monstertamers.auth.internal.domain.RefreshToken;
import com.monstertamers.auth.internal.persistence.RefreshTokenRepository;
import com.monstertamers.web.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T20:00:00Z");
    private static final Duration TTL = Duration.ofDays(30);
    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AccessTokenIssuer accessTokenIssuer;

    private RefreshTokenCrypto crypto;
    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        crypto = new RefreshTokenCrypto();
        RefreshTokenProperties properties = new RefreshTokenProperties(
                TTL,
                new RefreshTokenProperties.Cookie("refresh_token", "/api/auth", true, "Strict")
        );
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new RefreshTokenService(refreshTokenRepository, crypto, accessTokenIssuer, properties, fixedClock);
    }

    @Test
    void issue_storesOnlyHashAndSetsExpiry() {
        String rawToken = service.issue(ACCOUNT_ID);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());

        RefreshToken saved = captor.getValue();
        assertThat(saved.getAccountId()).isEqualTo(ACCOUNT_ID);
        assertThat(saved.getTokenHash()).isEqualTo(crypto.sha256Hex(rawToken));
        assertThat(saved.getTokenHash()).isNotEqualTo(rawToken);
        assertThat(saved.getExpiresAt()).isEqualTo(NOW.plus(TTL));
        assertThat(saved.getRevokedAt()).isNull();
    }

    @Test
    void refresh_validToken_revokesOldAndIssuesNewPair() {
        String oldRawToken = "valid-raw-token";
        RefreshToken existing = token(crypto.sha256Hex(oldRawToken), NOW.plusSeconds(60), null);

        when(refreshTokenRepository.findByTokenHashForUpdate(existing.getTokenHash()))
                .thenReturn(Optional.of(existing));
        when(accessTokenIssuer.issue(ACCOUNT_ID)).thenReturn("new-access-token");

        AuthTokens result = service.refresh(oldRawToken);

        assertThat(existing.getRevokedAt()).isEqualTo(NOW);
        assertThat(result.accessToken()).isEqualTo("new-access-token");
        assertThat(result.refreshToken()).isNotBlank().isNotEqualTo(oldRawToken);
        verify(refreshTokenRepository, never()).revokeAllActiveByAccountId(any(), any());
    }

    @Test
    void refresh_reusedRevokedToken_revokesAllForAccountAndRejects() {
        String reusedRawToken = "reused-raw-token";
        RefreshToken revoked = token(crypto.sha256Hex(reusedRawToken), NOW.plusSeconds(60), NOW.minusSeconds(10));

        when(refreshTokenRepository.findByTokenHashForUpdate(revoked.getTokenHash()))
                .thenReturn(Optional.of(revoked));

        Throwable thrown = catchThrowable(() -> service.refresh(reusedRawToken));

        assertRefreshTokenInvalid(thrown);
        verify(refreshTokenRepository).revokeAllActiveByAccountId(ACCOUNT_ID, NOW);
    }

    @Test
    void refresh_expiredToken_rejected() {
        String expiredRawToken = "expired-raw-token";
        RefreshToken expired = token(crypto.sha256Hex(expiredRawToken), NOW.minusSeconds(1), null);

        when(refreshTokenRepository.findByTokenHashForUpdate(expired.getTokenHash()))
                .thenReturn(Optional.of(expired));

        Throwable thrown = catchThrowable(() -> service.refresh(expiredRawToken));

        assertRefreshTokenInvalid(thrown);
        verify(refreshTokenRepository, never()).revokeAllActiveByAccountId(any(), any());
    }

    @Test
    void refresh_unknownOrBlankToken_rejected() {
        when(refreshTokenRepository.findByTokenHashForUpdate(crypto.sha256Hex("unknown")))
                .thenReturn(Optional.empty());

        assertRefreshTokenInvalid(catchThrowable(() -> service.refresh("unknown")));
        assertRefreshTokenInvalid(catchThrowable(() -> service.refresh("   ")));
        assertRefreshTokenInvalid(catchThrowable(() -> service.refresh(null)));
    }

    @Test
    void revoke_activeToken_marksRevoked() {
        String rawToken = "active-raw-token";
        RefreshToken active = token(crypto.sha256Hex(rawToken), NOW.plusSeconds(60), null);
        when(refreshTokenRepository.findByTokenHash(active.getTokenHash()))
                .thenReturn(Optional.of(active));

        service.revoke(rawToken);

        assertThat(active.getRevokedAt()).isEqualTo(NOW);
        verify(refreshTokenRepository).save(active);
    }

    @Test
    void revoke_unknownAlreadyRevokedOrBlank_isNoOp() {
        String alreadyRevokedRaw = "already-revoked";
        RefreshToken revoked = token(crypto.sha256Hex(alreadyRevokedRaw), NOW.plusSeconds(60), NOW.minusSeconds(30));
        when(refreshTokenRepository.findByTokenHash(revoked.getTokenHash()))
                .thenReturn(Optional.of(revoked));
        when(refreshTokenRepository.findByTokenHash(crypto.sha256Hex("unknown")))
                .thenReturn(Optional.empty());

        service.revoke(alreadyRevokedRaw);
        service.revoke("unknown");
        service.revoke("   ");
        service.revoke(null);

        verify(refreshTokenRepository, never()).save(any());
    }

    private static RefreshToken token(String hash, Instant expiresAt, Instant revokedAt) {
        RefreshToken token = new RefreshToken();
        token.setId(UUID.randomUUID());
        token.setAccountId(ACCOUNT_ID);
        token.setTokenHash(hash);
        token.setExpiresAt(expiresAt);
        token.setRevokedAt(revokedAt);
        return token;
    }

    private static void assertRefreshTokenInvalid(Throwable thrown) {
        assertThat(thrown).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(ex.getBody().getProperties()).containsEntry("code", "auth.refresh_token_invalid");
        });
    }
}