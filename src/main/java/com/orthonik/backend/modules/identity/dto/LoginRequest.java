package com.orthonik.backend.modules.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(

        @NotBlank
        @Size(max = 255)
        String email,

        @NotBlank
        @Size(max = 128)
        String password
) {

    // never print the password
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + "]";
    }
}