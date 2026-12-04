package com.orthonik.backend.modules.wallet.repository;

import com.orthonik.backend.modules.wallet.entity.Wallet;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface WalletRepository extends JpaRepository<Wallet, UUID> {

    Page<Wallet> findByUserId(UUID userId, Pageable pageable);

    Optional<Wallet> findByIdAndUserId(UUID id, UUID userId);
}
