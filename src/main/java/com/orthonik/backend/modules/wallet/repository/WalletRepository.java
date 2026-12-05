package com.orthonik.backend.modules.wallet.repository;

import com.orthonik.backend.modules.wallet.entity.Wallet;
import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import com.orthonik.backend.modules.wallet.entity.WalletType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WalletRepository extends JpaRepository<Wallet, UUID> {

    Page<Wallet> findByUserId(UUID userId, Pageable pageable);

    Optional<Wallet> findByIdAndUserId(UUID id, UUID userId);

    // Returns only the column, so the wallet is not cached before it is locked.
    @Query("select w.currency from Wallet w where w.id = :id and w.userId = :userId")
    Optional<WalletCurrency> findCurrencyByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("select w.currency from Wallet w where w.id = :id and w.type = :type")
    Optional<WalletCurrency> findCurrencyByIdAndType(@Param("id") UUID id, @Param("type") WalletType type);

    @Query("select w.id from Wallet w where w.type = :type and w.currency = :currency")
    Optional<UUID> findIdByTypeAndCurrency(@Param("type") WalletType type,
                                           @Param("currency") WalletCurrency currency);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.id = :id")
    Optional<Wallet> findByIdForUpdate(@Param("id") UUID id);
}