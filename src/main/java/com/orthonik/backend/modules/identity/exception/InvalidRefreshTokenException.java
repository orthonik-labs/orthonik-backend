package com.orthonik.backend.modules.identity.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

/**
 * One generic error for every refresh failure (missing, unknown, expired, already used, revoked,
 * or the account is blocked), so the response reveals nothing about why.
 */
public class InvalidRefreshTokenException extends ApiException {

    public InvalidRefreshTokenException() {
        super(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Invalid or expired refresh token");
    }
}