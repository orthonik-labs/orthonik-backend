package com.orthonik.backend.modules.wallet.exception;

import com.orthonik.backend.common.exception.ApiException;
import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import org.springframework.http.HttpStatus;

public class UnsupportedCurrencyException extends ApiException {

    public UnsupportedCurrencyException(WalletCurrency currency) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "UNSUPPORTED_CURRENCY", "Currency " + currency + " is not supported");
    }
}
