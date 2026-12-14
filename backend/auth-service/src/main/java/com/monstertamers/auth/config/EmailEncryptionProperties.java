package com.monstertamers.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.crypto")
public record EmailEncryptionProperties(String emailKey) {

    public EmailEncryptionProperties {
        if (emailKey == null || emailKey.isBlank() || emailKey.length() < 32) {
            throw new IllegalStateException(
                    "app.crypto.email-key must be configured and at least 32 characters long"
            );
        }
    }
}