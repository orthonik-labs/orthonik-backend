package com.orthonik.backend.modules.transaction.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.Map;

@Validated
@ConfigurationProperties("app.limits")
public record LimitProperties(
        @NotNull ZoneId zone,
        @NotEmpty Map<String, @Valid Limit> currencies
) {

    public record Limit(
            @NotNull @Positive BigDecimal perTransaction,
            @NotNull @Positive BigDecimal daily
    ) {
    }
}