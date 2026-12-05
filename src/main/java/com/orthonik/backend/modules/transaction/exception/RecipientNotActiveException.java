package com.orthonik.backend.modules.transaction.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class RecipientNotActiveException extends ApiException {
    public RecipientNotActiveException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "RECIPIENT_NOT_ACTIVE", "Recipient cannot receive money");
    }
}