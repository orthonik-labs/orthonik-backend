package com.orthonik.backend.modules.transaction.service;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class MockBankPayout implements BankPayout {

    @Override
    public void send(String reference, BigDecimal amount, String currency) {
        // Simulated: always succeeds.
    }
}