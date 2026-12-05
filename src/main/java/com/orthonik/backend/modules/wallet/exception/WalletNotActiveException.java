package com.orthonik.backend.modules.wallet.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class WalletNotActiveException extends ApiException {
    public WalletNotActiveException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "WALLET_NOT_ACTIVE",
                "Wallet status does not allow this operation");
    }
}