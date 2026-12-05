package com.orthonik.backend.modules.transaction.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class RequestInProgressException extends ApiException {
    public RequestInProgressException() {
        super(HttpStatus.CONFLICT, "REQUEST_IN_PROGRESS",
                "A request with this Idempotency-Key is still in progress");
    }
}