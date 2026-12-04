package com.orthonik.backend.modules.identity.dto;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn
) {

    // never print the token
    @Override
    public String toString() {
        return "LoginResponse[tokenType=" + tokenType + ", expiresIn=" + expiresIn + "]";
    }
}