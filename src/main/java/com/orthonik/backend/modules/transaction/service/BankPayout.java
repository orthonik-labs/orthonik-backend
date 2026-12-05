package com.orthonik.backend.modules.transaction.service;

import java.math.BigDecimal;

/** External bank that receives withdrawals. */
public interface BankPayout {
    void send(String reference, BigDecimal amount, String currency);
}