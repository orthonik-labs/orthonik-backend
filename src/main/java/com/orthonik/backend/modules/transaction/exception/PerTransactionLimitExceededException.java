package com.orthonik.backend.modules.transaction.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class PerTransactionLimitExceededException extends ApiException {
    public PerTransactionLimitExceededException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "PER_TRANSACTION_LIMIT_EXCEEDED",
                "Amount is above the per-transaction limit");
    }
}