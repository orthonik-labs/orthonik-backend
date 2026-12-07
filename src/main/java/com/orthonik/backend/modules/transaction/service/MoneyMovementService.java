package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.ledger.dto.RecordEntriesCommand;
import com.orthonik.backend.modules.ledger.service.LedgerService;
import com.orthonik.backend.modules.transaction.dto.CreateMovementCommand;
import com.orthonik.backend.modules.transaction.dto.CreateTransferCommand;
import com.orthonik.backend.modules.transaction.dto.TransactionResponse;
import com.orthonik.backend.modules.transaction.entity.ParticipantDirection;
import com.orthonik.backend.modules.transaction.entity.Transaction;
import com.orthonik.backend.modules.transaction.entity.TransactionParticipant;
import com.orthonik.backend.modules.transaction.entity.TransactionType;
import com.orthonik.backend.modules.transaction.exception.RecipientNotActiveException;
import com.orthonik.backend.modules.transaction.exception.UserNotActiveException;
import com.orthonik.backend.modules.transaction.mapper.TransactionMapper;
import com.orthonik.backend.modules.transaction.repository.TransactionParticipantRepository;
import com.orthonik.backend.modules.transaction.repository.TransactionRepository;
import com.orthonik.backend.modules.user.service.UserService;
import com.orthonik.backend.modules.wallet.dto.FundsDirection;
import com.orthonik.backend.modules.wallet.dto.FundsMovement;
import com.orthonik.backend.modules.wallet.dto.MoveFundsCommand;
import com.orthonik.backend.modules.wallet.dto.TransferFundsCommand;
import com.orthonik.backend.modules.wallet.dto.TransferMovement;
import com.orthonik.backend.modules.wallet.service.WalletMovementService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MoneyMovementService {

    private final IdempotencyService idempotencyService;
    private final UserService userService;
    private final WalletMovementService walletMovementService;
    private final LimitService limitService;
    private final LedgerService ledgerService;
    private final TransactionRepository transactionRepository;
    private final TransactionParticipantRepository participantRepository;
    private final TransactionMapper transactionMapper;
    private final PaymentSource paymentSource;
    private final BankPayout bankPayout;

    @Transactional
    public TransactionResponse topUp(CreateMovementCommand command) {
        return moveExternal(TransactionType.TOPUP, command);
    }

    @Transactional
    public TransactionResponse withdraw(CreateMovementCommand command) {
        return moveExternal(TransactionType.WITHDRAWAL, command);
    }

    @Transactional
    public TransactionResponse transfer(CreateTransferCommand command) {
        String payload = TransactionType.TRANSFER + "|" + command.sourceWalletId() + "|"
                + command.destinationWalletId() + "|" + canonical(command.amount());
        Optional<TransactionResponse> replay =
                idempotencyService.claim(command.userId(), command.idempotencyKey(), payload);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (!isActive(command.userId())) {
            throw new UserNotActiveException();
        }

        BigDecimal amount = command.amount().setScale(4);
        TransferMovement transfer = walletMovementService.transfer(new TransferFundsCommand(
                command.userId(), command.sourceWalletId(), command.destinationWalletId(), amount));
        // A failure here rolls back the balance changes.
        if (!isActive(transfer.recipientUserId())) {
            throw new RecipientNotActiveException();
        }

        FundsMovement movement = transfer.movement();
        Transaction transaction = record(command.userId(), TransactionType.TRANSFER, amount,
                movement, "Wallet transfer");

        // The sender sees the recipient, and the recipient sees the sender.
        participantRepository.saveAll(List.of(
                TransactionParticipant.of(transaction.getId(), command.userId(), movement.debitWalletId(),
                        ParticipantDirection.DEBIT, transfer.recipientUserId(),
                        movement.debitBalanceAfter(), transaction.getCreatedAt()),
                TransactionParticipant.of(transaction.getId(), transfer.recipientUserId(), movement.creditWalletId(),
                        ParticipantDirection.CREDIT, command.userId(),
                        movement.creditBalanceAfter(), transaction.getCreatedAt())));

        TransactionResponse response = transactionMapper.toResponse(transaction);
        idempotencyService.store(command.userId(), command.idempotencyKey(), payload, response);
        return response;
    }

    private TransactionResponse moveExternal(TransactionType type, CreateMovementCommand command) {
        String payload = type + "|" + command.walletId() + "|" + canonical(command.amount());
        Optional<TransactionResponse> replay =
                idempotencyService.claim(command.userId(), command.idempotencyKey(), payload);
        if (replay.isPresent()) {
            return replay.get();
        }
        if (!isActive(command.userId())) {
            throw new UserNotActiveException();
        }

        boolean topUp = type == TransactionType.TOPUP;
        BigDecimal amount = command.amount().setScale(4);
        FundsMovement movement = walletMovementService.move(new MoveFundsCommand(
                command.walletId(), command.userId(), amount,
                topUp ? FundsDirection.IN : FundsDirection.OUT));

        Transaction transaction = record(command.userId(), type, amount, movement,
                topUp ? "Top-up from simulated source" : "Withdrawal to simulated bank account");

        // The other side is the system wallet, so there is no counterparty user.
        participantRepository.save(TransactionParticipant.of(transaction.getId(), command.userId(),
                topUp ? movement.creditWalletId() : movement.debitWalletId(),
                topUp ? ParticipantDirection.CREDIT : ParticipantDirection.DEBIT,
                null,
                topUp ? movement.creditBalanceAfter() : movement.debitBalanceAfter(),
                transaction.getCreatedAt()));

        if (topUp) {
            paymentSource.collect(transaction.getReference(), amount, movement.currency());
        } else {
            bankPayout.send(transaction.getReference(), amount, movement.currency());
        }

        TransactionResponse response = transactionMapper.toResponse(transaction);
        idempotencyService.store(command.userId(), command.idempotencyKey(), payload, response);
        return response;
    }

    private Transaction record(UUID initiatedBy, TransactionType type, BigDecimal amount,
                               FundsMovement movement, String description) {
        limitService.check(initiatedBy, type, movement.currency(), amount);

        String reference = "TXN-" + UUID.randomUUID().toString().replace("-", "");
        Transaction transaction = transactionRepository.saveAndFlush(Transaction.completed(
                initiatedBy, type, amount, movement.currency(), reference, description));
        ledgerService.record(new RecordEntriesCommand(
                transaction.getId(), amount,
                movement.debitWalletId(), movement.debitBalanceAfter(),
                movement.creditWalletId(), movement.creditBalanceAfter()));
        return transaction;
    }

    // Compared by name so this module does not import user.entity.
    private boolean isActive(UUID userId) {
        return "ACTIVE".equals(userService.getById(userId).status().name());
    }

    // "100" and "100.00" must give the same hash.
    private String canonical(BigDecimal amount) {
        return amount.stripTrailingZeros().toPlainString();
    }
}