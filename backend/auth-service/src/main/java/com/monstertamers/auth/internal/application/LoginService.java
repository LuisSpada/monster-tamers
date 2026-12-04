package com.monstertamers.auth.internal.application;

import com.monstertamers.auth.internal.domain.Account;
import com.monstertamers.auth.internal.error.AuthErrorCode;
import com.monstertamers.auth.internal.persistence.AccountRepository;
import com.monstertamers.auth.internal.web.dto.request.LoginRequest;
import com.monstertamers.web.error.ApiException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LoginService {

    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptLimiter loginAttemptLimiter;

    public AuthTokens login(LoginRequest request) {
        loginAttemptLimiter.checkNotBlocked(request.email());

        Optional<Account> account = accountRepository.findByEmail(request.email());
        if (account.isEmpty() || !passwordEncoder.matches(request.password(), account.get().getPassword())) {
            loginAttemptLimiter.recordFailure(request.email());
            throw new ApiException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        String accessToken = accessTokenIssuer.issue(account.get().getId());
        String refreshToken = refreshTokenService.issue(account.get().getId());
        return new AuthTokens(accessToken, refreshToken);
    }
}