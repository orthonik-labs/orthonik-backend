package com.orthonik.backend.modules.transaction;

import com.orthonik.backend.modules.identity.security.JwtService;
import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Database helpers for money tests, which commit real rows. */
class MoneyTestData {

    private final JdbcTemplate jdbcTemplate;
    private final JwtService jwtService;

    MoneyTestData(JdbcTemplate jdbcTemplate, JwtService jwtService) {
        this.jdbcTemplate = jdbcTemplate;
        this.jwtService = jwtService;
    }

    UUID insertUser(String email) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (email, password_hash, full_name) VALUES (?, 'hash', 'Test User') RETURNING id",
                UUID.class, email);
    }

    UUID insertWallet(UUID ownerId, String currency) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO wallets (user_id, currency) VALUES (?, ?) RETURNING id",
                UUID.class, ownerId, currency);
    }

    String bearer(UUID userId, String email) {
        return "Bearer " + jwtService.generateAccessToken(UserDetailsImpl.fromClaims(userId, email, "USER"));
    }

    void freezeUser(UUID userId) {
        jdbcTemplate.update("UPDATE users SET status = 'FROZEN' WHERE id = ?", userId);
    }

    BigDecimal balance(UUID walletId) {
        return jdbcTemplate.queryForObject("SELECT balance FROM wallets WHERE id = ?", BigDecimal.class, walletId);
    }

    BigDecimal systemBalance(String currency) {
        return jdbcTemplate.queryForObject(
                "SELECT balance FROM wallets WHERE type = 'SYSTEM' AND currency = ?", BigDecimal.class, currency);
    }

    int transactionCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Integer.class);
    }

    /** Every transaction is balanced and every wallet balance matches the ledger. */
    void assertLedgerConsistent() {
        Integer unbalanced = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM (
                    SELECT transaction_id FROM ledger_entries
                    GROUP BY transaction_id
                    HAVING count(*) <> 2
                        OR sum(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END) <> 0
                ) unbalanced
                """, Integer.class);
        Integer mismatched = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM wallets w
                WHERE w.balance <> (
                    SELECT coalesce(sum(CASE WHEN l.direction = 'CREDIT' THEN l.amount ELSE -l.amount END), 0)
                    FROM ledger_entries l WHERE l.wallet_id = w.id
                )
                """, Integer.class);
        assertThat(unbalanced).isZero();
        assertThat(mismatched).isZero();
    }

    /** Only for the throwaway test database. TRUNCATE does not fire the append-only trigger. */
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE ledger_entries");
        jdbcTemplate.update("DELETE FROM idempotency_keys");
        jdbcTemplate.update("DELETE FROM transactions");
        jdbcTemplate.update("DELETE FROM wallets WHERE type = 'USER'");
        jdbcTemplate.update("UPDATE wallets SET balance = 0 WHERE type = 'SYSTEM'");
        jdbcTemplate.update("DELETE FROM users");
    }
}