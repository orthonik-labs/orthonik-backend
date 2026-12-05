package com.orthonik.backend.modules.transaction.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class DailyLimitExceededException extends ApiException {
    public DailyLimitExceededException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "DAILY_LIMIT_EXCEEDED",
                "Daily limit would be exceeded");
    }
}