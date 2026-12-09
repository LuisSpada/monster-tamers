package com.monstertamers.auth.internal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

import com.monstertamers.auth.internal.persistence.EmailEncryptionConverter;

import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "registration_attempt")
@Getter
@Setter
public class RegistrationAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @Convert(converter = EmailEncryptionConverter.class)
    @Column(name = "email", nullable = false, length = 512)
    private String email;

    @Column(name = "password", nullable = false)
    private String password;

    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;
}
