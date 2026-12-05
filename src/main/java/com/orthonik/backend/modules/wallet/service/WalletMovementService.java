package com.orthonik.backend.modules.wallet.service;

import com.orthonik.backend.modules.wallet.dto.FundsDirection;
import com.orthonik.backend.modules.wallet.dto.FundsMovement;
import com.orthonik.backend.modules.wallet.dto.MoveFundsCommand;
import com.orthonik.backend.modules.wallet.dto.TransferFundsCommand;
import com.orthonik.backend.modules.wallet.dto.TransferMovement;
import com.orthonik.backend.modules.wallet.entity.Wallet;
import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import com.orthonik.backend.modules.wallet.entity.WalletStatus;
import com.orthonik.backend.modules.wallet.entity.WalletType;
import com.orthonik.backend.modules.wallet.exception.CurrencyMismatchException;
import com.orthonik.backend.modules.wallet.exception.InsufficientFundsException;
import com.orthonik.backend.modules.wallet.exception.SameWalletTransferException;
import com.orthonik.backend.modules.wallet.exception.WalletNotActiveException;
import com.orthonik.backend.modules.wallet.exception.WalletNotFoundException;
import com.orthonik.backend.modules.wallet.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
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

        Map<UUID, Wallet> locked = lockInIdOrder(command.walletId(), systemWalletId);
        Wallet userWallet = locked.get(command.walletId());
        Wallet systemWallet = locked.get(systemWalletId);

        if (command.direction() == FundsDirection.IN) {
            requireNotClosed(userWallet);
            return apply(systemWallet, userWallet, command.amount());
        }
        requireCanSend(userWallet, command.amount());
        return apply(userWallet, systemWallet, command.amount());
    }

    /** Moves money from the sender's wallet to another user wallet of the same currency. */
    @Transactional(propagation = Propagation.MANDATORY)
    public TransferMovement transfer(TransferFundsCommand command) {
        if (command.sourceWalletId().equals(command.destinationWalletId())) {
            throw new SameWalletTransferException();
        }
        WalletCurrency sourceCurrency = walletRepository
                .findCurrencyByIdAndUserId(command.sourceWalletId(), command.userId())
                .orElseThrow(WalletNotFoundException::new);
        WalletCurrency destinationCurrency = walletRepository
                .findCurrencyByIdAndType(command.destinationWalletId(), WalletType.USER)
                .orElseThrow(WalletNotFoundException::new);
        if (sourceCurrency != destinationCurrency) {
            throw new CurrencyMismatchException();
        }

        Map<UUID, Wallet> locked = lockInIdOrder(command.sourceWalletId(), command.destinationWalletId());
        Wallet source = locked.get(command.sourceWalletId());
        Wallet destination = locked.get(command.destinationWalletId());

        requireCanSend(source, command.amount());
        requireNotClosed(destination);

        return new TransferMovement(destination.getUserId(), apply(source, destination, command.amount()));
    }

    /**
     * The only place that locks wallets for money movement. Every caller gets the
     * same order (Java UUID order), so two requests cannot deadlock on wallets.
     */
    private Map<UUID, Wallet> lockInIdOrder(UUID first, UUID second) {
        boolean firstIsLower = first.compareTo(second) < 0;
        Wallet lower = lock(firstIsLower ? first : second);
        Wallet higher = lock(firstIsLower ? second : first);
        return Map.of(lower.getId(), lower, higher.getId(), higher);
    }

    private Wallet lock(UUID walletId) {
        return walletRepository.findByIdForUpdate(walletId).orElseThrow(WalletNotFoundException::new);
    }

    private void requireNotClosed(Wallet wallet) {
        if (wallet.getStatus() == WalletStatus.CLOSED) {
            throw new WalletNotActiveException();
        }
    }

    private void requireCanSend(Wallet wallet, BigDecimal amount) {
        if (wallet.getStatus() != WalletStatus.ACTIVE) {
            throw new WalletNotActiveException();
        }
        if (wallet.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException();
        }
    }

    private FundsMovement apply(Wallet debited, Wallet credited, BigDecimal amount) {
        debited.debit(amount);
        credited.credit(amount);
        return new FundsMovement(debited.getCurrency().name(),
                debited.getId(), debited.getBalance(),
                credited.getId(), credited.getBalance());
    }
}