package com.orthonik.backend.modules.wallet.mapper;

import com.orthonik.backend.modules.wallet.dto.WalletResponse;
import com.orthonik.backend.modules.wallet.entity.Wallet;
import org.mapstruct.Mapper;

import java.math.BigDecimal;

@Mapper(componentModel = "spring")
public interface WalletMapper {

    WalletResponse toResponse(Wallet wallet);

    /** Money is sent as a plain string, never in scientific notation. */
    default String toAmount(BigDecimal amount) {
        return amount == null ? null : amount.toPlainString();
    }
}
