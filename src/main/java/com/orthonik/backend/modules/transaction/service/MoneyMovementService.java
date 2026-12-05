package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.ledger.dto.RecordEntriesCommand;
import com.orthonik.backend.modules.ledger.service.LedgerService;
import com.orthonik.backend.modules.transaction.dto.CreateMovementCommand;
import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.entity.Transaction;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.exception.UserNotActiveException;
import com.orthonik.backend.modules.transaction.mapper.TransactionMapper;
import com.orthonik.backend.modules.transaction.repository.TransactionRepository;
import com.orthonik.backend.modules.user.service.UserService;
import com.orthonik.backend.modules.wallet.dto.FundsDirection;
import com.orthonik.backend.modules.wallet.dto.FundsMovement;
import com.orthonik.backend.modules.wallet.dto.MoveFundsCommand;
import com.orthonik.backend.modules.wallet.service.WalletMovementService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MoneyMovementService {

    private final IdempotencyService idempotencyService;
    private final UserService userService;
    private final WalletMovementService walletMovementService;
    private final LedgerService ledgerService;
    private final TransactionRepository transactionRepository;
    private final TransactionMapper transactionMapper;
    private final PaymentSource paymentSource;
    private final BankPayout bankPayout;

    @Transactional
    public TransactionResponse topUp(CreateMovementCommand command) {
        return execute(TransactionType.TOPUP, command);
    }

    @Transactional
    public TransactionResponse withdraw(CreateMovementCommand command) {
        return execute(TransactionType.WITHDRAWAL, command);
    }

    private TransactionResponse execute(TransactionType type, CreateMovementCommand command) {
        Optional<TransactionResponse> replay = idempotencyService.claim(type, command);
        if (replay.isPresent()) {
            return replay.get();
        }
        // Compared by name so this module does not import user.entity.
        if (!"ACTIVE".equals(userService.getById(command.userId()).status().name())) {
            throw new UserNotActiveException();
        }

        boolean topUp = type == TransactionType.TOPUP;
        BigDecimal amount = command.amount().setScale(4);
        FundsMovement movement = walletMovementService.move(new MoveFundsCommand(
                command.walletId(), command.userId(), amount,
                topUp ? FundsDirection.IN : FundsDirection.OUT));

        String reference = "TXN-" + UUID.randomUUID().toString().replace("-", "");
        Transaction transaction = transactionRepository.saveAndFlush(Transaction.completed(
                type, amount, movement.currency(), reference,
                topUp ? "Top-up from simulated source" : "Withdrawal to simulated bank account"));

        ledgerService.record(new RecordEntriesCommand(
                transaction.getId(), amount,
                movement.debitWalletId(), movement.debitBalanceAfter(),
                movement.creditWalletId(), movement.creditBalanceAfter()));

        if (topUp) {
            paymentSource.collect(reference, amount, movement.currency());
        } else {
            bankPayout.send(reference, amount, movement.currency());
        }

        TransactionResponse response = transactionMapper.toResponse(transaction);
        idempotencyService.store(type, command, response);
        return response;
    }
}