-- Who started each transaction. Needed to total a user's daily usage.

ALTER TABLE transactions
    ADD COLUMN initiated_by UUID;

-- Backfill from the ledger. A transfer has two user wallets, and the sender is the debit side.
UPDATE transactions t
SET initiated_by = w.user_id
    FROM ledger_entries l
         JOIN wallets w ON w.id = l.wallet_id
WHERE l.transaction_id = t.id
  AND w.type = 'USER'
  AND (t.type <> 'TRANSFER' OR l.direction = 'DEBIT');

ALTER TABLE transactions
    ALTER COLUMN initiated_by SET NOT NULL;

ALTER TABLE transactions
    ADD CONSTRAINT fk_transactions_users FOREIGN KEY (initiated_by) REFERENCES users (id);

-- Matches the daily usage query.
CREATE INDEX idx_transactions_initiated_by
    ON transactions (initiated_by, type, currency, created_at);