-- V3__add_currency_checks.sql
ALTER TABLE wallets
    ADD CONSTRAINT chk_wallets_currency CHECK (currency IN ('BDT', 'USD'));

ALTER TABLE transactions
    ADD CONSTRAINT chk_transactions_currency CHECK (currency IN ('BDT', 'USD'));