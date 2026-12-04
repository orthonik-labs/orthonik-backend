package com.orthonik.backend.modules.identity.service;

import java.time.Duration;

/**
 * A freshly created refresh token. The raw value exists only here, long enough to be put into
 * the cookie. The database keeps only its hash.
 */
public record IssuedRefreshToken(String token, Duration maxAge) {

    // never print the token
    @Override
    public String toString() {
        return "IssuedRefreshToken[maxAge=" + maxAge + "]";
    }
}