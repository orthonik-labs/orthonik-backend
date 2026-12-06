-- V6__create_transaction_participants.sql
-- One row per user per transaction. Powers transaction history and statements.
CREATE TABLE transaction_participants (
                                          id                   BIGINT GENERATED ALWAYS AS IDENTITY,
                                          transaction_id       UUID        NOT NULL,
                                          user_id              UUID        NOT NULL,
                                          direction            VARCHAR(6)  NOT NULL,
                                          counterparty_user_id UUID,
                                          created_at           TIMESTAMPTZ NOT NULL,
                                          CONSTRAINT pk_transaction_participants PRIMARY KEY (id),
                                          CONSTRAINT fk_transaction_participants_transactions
                                              FOREIGN KEY (transaction_id) REFERENCES transactions (id),
                                          CONSTRAINT fk_transaction_participants_users
                                              FOREIGN KEY (user_id) REFERENCES users (id),
                                          CONSTRAINT fk_transaction_participants_counterparty_users
                                              FOREIGN KEY (counterparty_user_id) REFERENCES users (id),
                                          CONSTRAINT uk_transaction_participants_transaction_user
                                              UNIQUE (transaction_id, user_id),
                                          CONSTRAINT chk_transaction_participants_direction
                                              CHECK (direction IN ('DEBIT', 'CREDIT')),
                                          CONSTRAINT chk_transaction_participants_counterparty
                                              CHECK (counterparty_user_id IS NULL OR counterparty_user_id <> user_id)
);

-- Serves the history query: one user's rows, newest first.
CREATE INDEX idx_transaction_participants_user_created
    ON transaction_participants (user_id, created_at DESC, id DESC);