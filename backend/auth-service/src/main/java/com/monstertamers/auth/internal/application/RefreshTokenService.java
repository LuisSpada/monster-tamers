package com.monstertamers.auth.internal.application;

import com.monstertamers.auth.config.RefreshTokenProperties;
import com.monstertamers.auth.internal.domain.RefreshToken;
import com.monstertamers.auth.internal.error.AuthErrorCode;
import com.monstertamers.auth.internal.persistence.RefreshTokenRepository;
import com.monstertamers.web.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenCrypto refreshTokenCrypto;
    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenProperties properties;
    private final Clock clock;

    @Transactional
    public String issue(UUID accountId) {
        String rawToken = refreshTokenCrypto.generateOpaqueToken();
        RefreshToken entity = new RefreshToken();
        entity.setAccountId(accountId);
        entity.setTokenHash(refreshTokenCrypto.sha256Hex(rawToken));
        entity.setExpiresAt(clock.instant().plus(properties.ttl()));
        refreshTokenRepository.save(entity);
        return rawToken;
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthTokens refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(AuthErrorCode.REFRESH_TOKEN_INVALID);
        }

        Instant now = clock.instant();
        String tokenHash = refreshTokenCrypto.sha256Hex(rawToken);

        RefreshToken existing = refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new ApiException(AuthErrorCode.REFRESH_TOKEN_INVALID));

        if (existing.isRevoked()) {
            refreshTokenRepository.revokeAllActiveByAccountId(existing.getAccountId(), now);
            throw new ApiException(AuthErrorCode.REFRESH_TOKEN_INVALID);
        }

        if (existing.isExpired(now)) {
            throw new ApiException(AuthErrorCode.REFRESH_TOKEN_INVALID);
        }

        existing.setRevokedAt(now);
        refreshTokenRepository.save(existing);

        String newAccessToken = accessTokenIssuer.issue(existing.getAccountId());
        String newRefreshToken = issue(existing.getAccountId());
        return new AuthTokens(newAccessToken, newRefreshToken);
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String tokenHash = refreshTokenCrypto.sha256Hex(rawToken);
        refreshTokenRepository.findByTokenHash(tokenHash)
                .filter(token -> !token.isRevoked())
                .ifPresent(token -> {
                    token.setRevokedAt(clock.instant());
                    refreshTokenRepository.save(token);
                });
    }
}