-- System wallets are the other side of top-ups and withdrawals.
-- They have no owner and their balance may go negative.

ALTER TABLE wallets
    ADD COLUMN type VARCHAR(10) NOT NULL DEFAULT 'USER';

ALTER TABLE wallets
    ADD CONSTRAINT chk_wallets_type CHECK (type IN ('USER', 'SYSTEM'));

ALTER TABLE wallets
    ALTER COLUMN user_id DROP NOT NULL;

ALTER TABLE wallets
    ADD CONSTRAINT chk_wallets_owner CHECK (
        (type = 'USER' AND user_id IS NOT NULL)
            OR (type = 'SYSTEM' AND user_id IS NULL)
        );

-- Replace the unnamed V1 check (PostgreSQL named it wallets_balance_check).
ALTER TABLE wallets
DROP CONSTRAINT wallets_balance_check;

ALTER TABLE wallets
    ADD CONSTRAINT chk_wallets_balance_non_negative CHECK (type = 'SYSTEM' OR balance >= 0);

-- At most one system wallet per currency.
CREATE UNIQUE INDEX uk_wallets_system_currency ON wallets (currency) WHERE type = 'SYSTEM';

INSERT INTO wallets (user_id, currency, type)
VALUES (NULL, 'BDT', 'SYSTEM'),
       (NULL, 'USD', 'SYSTEM');