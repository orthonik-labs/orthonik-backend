-- V7__add_wallet_and_balance_to_transaction_participants.sql
-- Lets a statement show which wallet each line touched and the running balance.
ALTER TABLE transaction_participants
    ADD COLUMN wallet_id     UUID,
    ADD COLUMN balance_after NUMERIC(19,4);

-- Backfill from the ledger. A user has exactly one user-wallet entry per transaction.
UPDATE transaction_participants p
SET wallet_id     = l.wallet_id,
    balance_after = l.balance_after
    FROM ledger_entries l
         JOIN wallets w ON w.id = l.wallet_id
WHERE l.transaction_id = p.transaction_id
  AND w.user_id = p.user_id;

ALTER TABLE transaction_participants
    ALTER COLUMN wallet_id SET NOT NULL,
ALTER COLUMN balance_after SET NOT NULL;

ALTER TABLE transaction_participants
    ADD CONSTRAINT fk_transaction_participants_wallets
        FOREIGN KEY (wallet_id) REFERENCES wallets (id);