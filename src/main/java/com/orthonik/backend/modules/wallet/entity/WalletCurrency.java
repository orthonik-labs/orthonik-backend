package com.orthonik.backend.modules.wallet.entity;

public enum WalletCurrency {
    BDT,
    USD;

    public static boolean isSupported(WalletCurrency currency) {
        return currency != null && (currency == BDT || currency == USD);
    }
}
