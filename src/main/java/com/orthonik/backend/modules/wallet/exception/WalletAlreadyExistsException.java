package com.orthonik.backend.modules.wallet.exception;

import com.orthonik.backend.common.exception.ApiException;
import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import org.springframework.http.HttpStatus;

public class WalletAlreadyExistsException extends ApiException {

    public WalletAlreadyExistsException(WalletCurrency currency) {
        super(HttpStatus.CONFLICT, "WALLET_ALREADY_EXISTS", "A " + currency + " wallet already exists");
    }
}
