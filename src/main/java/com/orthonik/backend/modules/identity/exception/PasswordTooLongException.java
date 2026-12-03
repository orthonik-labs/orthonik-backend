package com.orthonik.backend.modules.identity.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class PasswordTooLongException extends ApiException {

    public PasswordTooLongException() {
        super(HttpStatus.BAD_REQUEST, "PASSWORD_TOO_LONG", "Password is too long (maximum 72 bytes)");
    }
}