package com.orthonik.backend.modules.wallet.exception;

import com.orthonik.backend.common.exception.ApiException;
import org.springframework.http.HttpStatus;

public class SameWalletTransferException extends ApiException {
    public SameWalletTransferException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "SAME_WALLET_TRANSFER",
                "Source and destination wallets must be different");
    }
}