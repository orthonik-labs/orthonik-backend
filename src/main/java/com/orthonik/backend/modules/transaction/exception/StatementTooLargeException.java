package com.orthonik.backend.modules.transaction.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class StatementTooLargeException extends ApiException {

    public StatementTooLargeException(int maxRows) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "STATEMENT_TOO_LARGE",
                "Too many transactions for a PDF statement (maximum " + maxRows
                        + "). Use a shorter period or the CSV format");
    }
}