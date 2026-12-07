package com.orthonik.backend.modules.transaction.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class InvalidHistoryFilterException extends ApiException {

    public InvalidHistoryFilterException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
    }
}