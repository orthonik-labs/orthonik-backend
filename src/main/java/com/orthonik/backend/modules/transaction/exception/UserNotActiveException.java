package com.orthonik.backend.modules.transaction.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class UserNotActiveException extends ApiException {
    public UserNotActiveException() {
        super(HttpStatus.FORBIDDEN, "USER_NOT_ACTIVE", "User account is not active");
    }
}