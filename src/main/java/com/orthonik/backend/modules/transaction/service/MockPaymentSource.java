package com.orthonik.backend.modules.transaction.service;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class MockPaymentSource implements PaymentSource {

    @Override
    public void collect(String reference, BigDecimal amount, String currency) {
        // Simulated: always succeeds.
    }
}