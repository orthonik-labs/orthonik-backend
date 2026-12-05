package com.orthonik.backend.modules.transaction.service;

import java.math.BigDecimal;

/** External source of top-up money. */
public interface PaymentSource {
    void collect(String reference, BigDecimal amount, String currency);
}