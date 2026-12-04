# Orthonik — Database Design

PostgreSQL, Hibernate with `ddl-auto: validate`, Flyway owns the schema (`src/main/resources/db/migration/`).

## Tables (MVP)

- `users`: id (UUID), email (unique), password_hash, full_name, role, status, created_at, updated_at
- `wallets`: id (UUID), user_id, currency, balance (cached), status, version (`@Version`), timestamps. Unique (user_id, currency)
- `transactions`: id (UUID), type, status, amount, currency, reference (unique), description, timestamps
- `ledger_entries`: id (BIGINT identity), transaction_id, wallet_id, direction (DEBIT/CREDIT), amount, balance_after, created_at
- `idempotency_keys`: id (BIGINT identity), idempotency_key, user_id, request_hash, response_status, response_body (JSONB), status, created_at. Unique (user_id, idempotency_key)
- `refresh_tokens` (V2): id (BIGINT identity), user_id, family_id, token_hash (SHA-256, unique), status (ACTIVE/ROTATED/REVOKED), issued_at, expires_at, session_expires_at. One ACTIVE token per family (partial unique index)

## Applied migrations

- `V1`: users, wallets, transactions, ledger_entries, idempotency_keys. The wallet unique constraint is named `uq_wallet_user_currency` and code depends on that name.
- `V2`: refresh_tokens.
- `V3` (TO CONFIRM): `chk_wallets_currency`, `chk_transactions_currency` limit currency to `BDT`, `USD`. Adding a currency needs a new migration and a new enum value.

## Rules

- Money: `NUMERIC(19,4)`, `BigDecimal` in Java. Never float or double.
- Ids: UUID for API-exposed entities, BIGINT identity for internal high-volume tables. Use `gen_random_uuid()`.
- Timestamps: `TIMESTAMPTZ`.
- Status, role, type, direction: `VARCHAR` + named `CHECK`, never native PostgreSQL enums. In Java use enums with `@Enumerated(EnumType.STRING)`.
- Name every constraint: `pk_<table>`, `fk_<table>_<referenced_table>`, `uk_<table>_<column>`, `chk_<table>_<description>`. Indexes: `idx_<table>_<column>`. Tables and columns: plural `snake_case`. The current V1 migration predates this rule (unnamed constraints); apply it to everything new.
- Add an index only for a real query pattern. Skip it if a unique constraint or composite index already covers it.
- No cascading deletes on financial records.

## Ledger and money safety

- `ledger_entries` is append-only (a trigger blocks UPDATE and DELETE). Fix mistakes with reversing entries.
- Each entry has one wallet and one direction. For every transaction, total debits equal total credits.
- The ledger is the source of truth. `wallets.balance` is a cached value that must reconcile with it.
- Wallets use optimistic locking (`@Version`). Transfers lock both wallets in id order to avoid deadlocks.
- Money-moving endpoints require an `Idempotency-Key`. Same key and same request returns the stored response. Same key with a different request is a conflict.

## Migrations

- Name: `V{n}__{description}.sql` (uppercase V, two underscores, sequential, never reuse a number).
- A migration holds only the new change, never a copy of earlier ones.
- Never edit an applied migration. Add a new one. Never delete applied migrations.
- Write the migration first, then the entity. `validate` must pass.
- Local-only exception: an unpushed migration may be edited, then reset the local database.
- Adding a `NOT NULL` column to a table with data: add a default, or add nullable, backfill, then tighten.