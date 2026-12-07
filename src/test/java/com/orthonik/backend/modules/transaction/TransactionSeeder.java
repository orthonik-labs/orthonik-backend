package com.orthonik.backend.modules.transaction;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Inserts users, wallets, transactions and participant rows directly, for read-side tests. */
public class TransactionSeeder {

    private final JdbcTemplate jdbc;

    public TransactionSeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID user(String email, String fullName) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into users (id, email, password_hash, full_name) values (?, ?, ?, ?)",
                id, email, "hash", fullName);
        return id;
    }

    public UUID wallet(UUID userId, String currency) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into wallets (id, user_id, currency, balance) values (?, ?, ?, ?)",
                id, userId, currency, BigDecimal.ZERO);
        return id;
    }

    public UUID topUp(String currency, BigDecimal amount, Instant at,
                      UUID userId, UUID walletId, BigDecimal balanceAfter) {
        UUID transactionId = transaction("TOPUP", "COMPLETED", currency, amount, userId,
                "Top-up from simulated source", at);
        participant(transactionId, userId, walletId, "CREDIT", null, balanceAfter, at);
        return transactionId;
    }

    public UUID withdrawal(String currency, BigDecimal amount, Instant at,
                           UUID userId, UUID walletId, BigDecimal balanceAfter) {
        UUID transactionId = transaction("WITHDRAWAL", "COMPLETED", currency, amount, userId,
                "Withdrawal to simulated bank account", at);
        participant(transactionId, userId, walletId, "DEBIT", null, balanceAfter, at);
        return transactionId;
    }

    public UUID transfer(String status, String currency, BigDecimal amount, Instant at,
                         UUID senderId, UUID senderWalletId, BigDecimal senderBalanceAfter,
                         UUID recipientId, UUID recipientWalletId, BigDecimal recipientBalanceAfter) {
        UUID transactionId = transaction("TRANSFER", status, currency, amount, senderId, "Wallet transfer", at);
        participant(transactionId, senderId, senderWalletId, "DEBIT", recipientId, senderBalanceAfter, at);
        participant(transactionId, recipientId, recipientWalletId, "CREDIT", senderId, recipientBalanceAfter, at);
        return transactionId;
    }

    private UUID transaction(String type, String status, String currency, BigDecimal amount,
                             UUID initiatedBy, String description, Instant at) {
        UUID id = UUID.randomUUID();
        OffsetDateTime time = OffsetDateTime.ofInstant(at, ZoneOffset.UTC);
        jdbc.update("""
                        insert into transactions
                            (id, type, status, amount, currency, reference, description, initiated_by, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                id, type, status, amount, currency, "TXN-" + id.toString().replace("-", ""),
                description, initiatedBy, time, time);
        return id;
    }

    private void participant(UUID transactionId, UUID userId, UUID walletId, String direction,
                             UUID counterpartyUserId, BigDecimal balanceAfter, Instant at) {
        OffsetDateTime time = OffsetDateTime.ofInstant(at, ZoneOffset.UTC);
        if (counterpartyUserId == null) {
            jdbc.update("""
                            insert into transaction_participants
                                (transaction_id, user_id, wallet_id, direction, balance_after, created_at)
                            values (?, ?, ?, ?, ?, ?)
                            """,
                    transactionId, userId, walletId, direction, balanceAfter, time);
        } else {
            jdbc.update("""
                            insert into transaction_participants
                                (transaction_id, user_id, wallet_id, direction, counterparty_user_id, balance_after, created_at)
                            values (?, ?, ?, ?, ?, ?, ?)
                            """,
                    transactionId, userId, walletId, direction, counterpartyUserId, balanceAfter, time);
        }
    }
}