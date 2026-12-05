package com.orthonik.backend.modules.wallet.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class CurrencyMismatchException extends ApiException {
    public CurrencyMismatchException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "CURRENCY_MISMATCH",
                "Both wallets must use the same currency");
    }
}