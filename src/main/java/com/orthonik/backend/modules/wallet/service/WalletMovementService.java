package com.orthonik.backend.modules.wallet.service;

import com.orthonik.backend.modules.wallet.dto.FundsDirection;
import com.orthonik.backend.modules.wallet.dto.FundsMovement;
import com.orthonik.backend.modules.wallet.dto.MoveFundsCommand;
import com.orthonik.backend.modules.wallet.entity.Wallet;
import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import com.orthonik.backend.modules.wallet.entity.WalletStatus;
import com.orthonik.backend.modules.wallet.entity.WalletType;
import com.orthonik.backend.modules.wallet.exception.InsufficientFundsException;
import com.orthonik.backend.modules.wallet.exception.WalletNotActiveException;
import com.orthonik.backend.modules.wallet.exception.WalletNotFoundException;
import com.orthonik.backend.modules.wallet.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WalletMovementService {

    private final WalletRepository walletRepository;

    /** Moves money between a user wallet and the system wallet of the same currency. */
    @Transactional(propagation = Propagation.MANDATORY)
    public FundsMovement move(MoveFundsCommand command) {
        WalletCurrency currency = walletRepository
                .findCurrencyByIdAndUserId(command.walletId(), command.userId())
                .orElseThrow(WalletNotFoundException::new);
        UUID systemWalletId = walletRepository
                .findIdByTypeAndCurrency(WalletType.SYSTEM, currency)
                .orElseThrow(() -> new IllegalStateException("No system wallet for " + currency));

        // Always lock in id order to avoid deadlocks. Transfers must use the same order.
        Wallet userWallet;
        Wallet systemWallet;
        if (command.walletId().compareTo(systemWalletId) < 0) {
            userWallet = lock(command.walletId());
            systemWallet = lock(systemWalletId);
        } else {
            systemWallet = lock(systemWalletId);
            userWallet = lock(command.walletId());
        }

        boolean incoming = command.direction() == FundsDirection.IN;
        checkAllowed(userWallet, command, incoming);

        Wallet debited = incoming ? systemWallet : userWallet;
        Wallet credited = incoming ? userWallet : systemWallet;
        debited.debit(command.amount());
        credited.credit(command.amount());

        return new FundsMovement(currency.name(),
                debited.getId(), debited.getBalance(),
                credited.getId(), credited.getBalance());
    }

    private Wallet lock(UUID walletId) {
        return walletRepository.findByIdForUpdate(walletId).orElseThrow(WalletNotFoundException::new);
    }

    private void checkAllowed(Wallet wallet, MoveFundsCommand command, boolean incoming) {
        if (wallet.getStatus() == WalletStatus.CLOSED
                || (!incoming && wallet.getStatus() == WalletStatus.FROZEN)) {
            throw new WalletNotActiveException();
        }
        if (!incoming && wallet.getBalance().compareTo(command.amount()) < 0) {
            throw new InsufficientFundsException();
        }
    }
}