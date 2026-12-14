package com.monstertamers.auth.internal.web.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(

        @NotBlank
        @Email
        @Size(max = 254)
        @NormalizedEmail
        String email,

        @NotBlank
        @Size(max = 72)
        String password
) {
}