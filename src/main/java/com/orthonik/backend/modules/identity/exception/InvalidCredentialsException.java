package com.orthonik.backend.modules.identity.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

/**
 * One generic error for every failed login (wrong password, unknown email, frozen or closed account),
 * so the response never reveals whether an email is registered or what state the account is in.
 */
public class InvalidCredentialsException extends ApiException {

    public InvalidCredentialsException() {
        super(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
    }
}
