# Orthonik — Database Design

PostgreSQL, Hibernate with `ddl-auto: validate`, Flyway owns the schema (`src/main/resources/db/migration/`).

## 1. Tables (MVP)

### users
- `id` (UUID)
- `email` (unique)
- `password_hash`
- `full_name`
- `role` (`USER`, `MERCHANT`, `ADMIN`)
- `status` (`ACTIVE`, `FROZEN`, `CLOSED`)
- `created_at`
- `updated_at`

### wallets
- `id` (UUID)
- `user_id` (UUID, nullable for system wallets)
- `type` (`USER`, `SYSTEM`)
- `currency` (`BDT`, `USD`)
- `balance` (cached)
- `status` (`ACTIVE`, `FROZEN`, `CLOSED`)
- `version` (`@Version`)
- `created_at`
- `updated_at`

Constraints:
- Unique (`user_id`, `currency`) for user wallets (`uq_wallet_user_currency`).
- System wallets must have `user_id = NULL`. User wallets must have a valid `user_id` (`chk_wallets_owner`).
- Wallet type must be either `USER` or `SYSTEM` (`chk_wallets_type`).
- User wallet balance can never be negative. System wallets may go negative (`chk_wallets_balance_non_negative`).
- At most one system wallet per currency (`uk_wallets_system_currency`).
- Currency is restricted to `BDT` and `USD` (`chk_wallets_currency`).

### transactions
- `id` (UUID)
- `type` (`TOPUP`, `WITHDRAWAL`, `TRANSFER`, `FEE`, `REFUND`)
- `status` (`PENDING`, `COMPLETED`, `FAILED`, `REVERSED`)
- `amount`
- `currency` (`BDT`, `USD`, `chk_transactions_currency`)
- `reference` (unique)
- `initiated_by` (UUID, NOT NULL, foreign key to `users`: who started the transaction; the sender for a transfer)
- `description`
- `created_at`
- `updated_at`

Only `COMPLETED` transactions of type `TOPUP`, `WITHDRAWAL` and `TRANSFER` are created today. `FEE` and `REFUND` have no ledger or participant shape yet.

### ledger_entries
- `id` (BIGINT identity)
- `transaction_id`
- `wallet_id`
- `direction` (`DEBIT`/`CREDIT`)
- `amount`
- `balance_after`
- `created_at`

### idempotency_keys
- `id` (BIGINT identity)
- `idempotency_key`
- `user_id`
- `request_hash`
- `response_status`
- `response_body` (JSONB)
- `status` (`IN_PROGRESS`/`COMPLETED`)
- `created_at`

Unique (`user_id`, `idempotency_key`).

### refresh_tokens (V2)
- `id` (BIGINT identity)
- `user_id`
- `family_id`
- `token_hash` (SHA-256, unique)
- `status` (`ACTIVE`/`ROTATED`/`REVOKED`)
- `issued_at`
- `expires_at`
- `session_expires_at`

One ACTIVE token per family (partial unique index).

### transaction_participants (V6, V7)

Read model for transaction history and statements. One row per user per transaction, owned by the `transaction` module.

- `id` (BIGINT identity)
- `transaction_id` (foreign key to `transactions`)
- `user_id` (foreign key to `users`)
- `wallet_id` (foreign key to `wallets`: the user's own wallet touched by the transaction)
- `direction` (`DEBIT`/`CREDIT`: from this user's side)
- `counterparty_user_id` (UUID, nullable, foreign key to `users`: the other user; NULL when the other side is a system wallet)
- `balance_after` (the user's wallet balance after this movement)
- `created_at` (copied from `transactions.created_at` by the application; no default)

Constraints:
- Unique (`transaction_id`, `user_id`).
- `direction` is `DEBIT` or `CREDIT`.
- `counterparty_user_id` is NULL or different from `user_id`.

Index:
- `idx_transaction_participants_user_created` on (`user_id`, `created_at DESC`, `id DESC`). It serves history (newest first) and statements (oldest first).

Rules:
- Rows are written in the same database transaction as the transaction and its ledger entries. A rejected or rolled-back movement leaves no rows.
- Top-up and withdrawal write one row (counterparty NULL). A transfer writes two rows: the sender (`DEBIT`, counterparty = recipient) and the recipient (`CREDIT`, counterparty = sender).
- Rows are never updated or deleted by the application. There is no trigger, as there is on `ledger_entries`.
- `status` is not copied, because it can change. It is read from `transactions`.
- The counterparty's name and email are not copied. They are looked up through `UserService`.
- `wallet_id` and `balance_after` are copies of ledger data. The ledger stays the source of truth.
- If the project is split into services, the foreign keys to `users` and `wallets` must be dropped, since those tables would belong to other services.

## 2. Applied Migrations

- `V1`: Creates `users`, `wallets`, `transactions`, `ledger_entries`, and `idempotency_keys`.
  - The wallet unique constraint is named `uq_wallet_user_currency`.
  - Application code depends on this constraint name.
- `V2`: Creates `refresh_tokens`.
- `V3`: Adds `chk_wallets_currency` and `chk_transactions_currency`.
  - Currency is restricted to `BDT` and `USD`.
  - Adding a currency requires a new migration and a corresponding Java enum update.
- `V4`: Adds `type` to `wallets` (`USER`, `SYSTEM`) and allows `user_id` to be NULL for system wallets.
  - Replaces the balance check with `chk_wallets_balance_non_negative`.
  - Adds one system wallet each for `BDT` and `USD`.
- `V5`: Adds `initiated_by` to `transactions` (backfilled from the ledger, then NOT NULL, with a foreign key and an index).
- `V6`: Creates `transaction_participants` and its index.
- `V7`: Adds `wallet_id` and `balance_after` to `transaction_participants` (added as nullable, backfilled from the ledger, then NOT NULL, with a foreign key to `wallets`).

The next migration is `V8`.

## 3. Database Conventions

### Money
- Use `NUMERIC(19,4)` for monetary values.
- Use `BigDecimal` in Java.
- Never use `float` or `double` for financial calculations.

### IDs
- Use UUID for API-exposed entities.
- Use BIGINT identity for internal high-volume tables.
- Use `gen_random_uuid()` for UUID generation.

### Timestamps
- Use `TIMESTAMPTZ` for timestamps.

### Enums and Status Fields
- Use `VARCHAR` with named `CHECK` constraints.
- Never use native PostgreSQL enums.
- In Java, use enums with `@Enumerated(EnumType.STRING)`.

### Naming Conventions

Constraints:
- Primary keys: `pk_<table>`
- Foreign keys: `fk_<table>_<referenced_table>`
- Unique constraints: `uk_<table>_<column>`
- Check constraints: `chk_<table>_<description>`

Indexes:
- `idx_<table>_<column>`

Tables and columns:
- Use plural `snake_case`.

The existing V1 migration predates these naming conventions and contains unnamed constraints and some `uq_` and `idx_ledger_` names. Apply the naming conventions to all new database objects.

### Indexing
- Add indexes only for actual query patterns.
- Avoid redundant indexes when a unique constraint or composite index already covers the query.
- Existing indexes:
  - `idx_wallets_user` on `wallets (user_id)`
  - `idx_transactions_created` on `transactions (created_at DESC)`
  - `idx_transactions_initiated_by` on `transactions (initiated_by, type, currency, created_at)` (daily limit usage)
  - `idx_ledger_wallet_created` on `ledger_entries (wallet_id, created_at DESC)`
  - `idx_ledger_transaction` on `ledger_entries (transaction_id)`
  - `idx_refresh_tokens_user_id`, `idx_refresh_tokens_family_id`, and the partial unique index `uk_refresh_tokens_family_active`
  - `idx_transaction_participants_user_created` on `transaction_participants`

### Deletion
- Never use cascading deletes on financial records.

## 4. Ledger and Money Safety

### Append-Only Ledger

- `ledger_entries` is append-only.
- A database trigger blocks `UPDATE` and `DELETE`. `TRUNCATE` does not fire it, so tests use `TRUNCATE` to clean up.
- Mistakes must be corrected through reversing entries, never by modifying existing ledger records.

### Double-Entry Bookkeeping

- Each ledger entry belongs to one wallet and has one direction (`DEBIT` or `CREDIT`).
- For every transaction, total debits must equal total credits.
- Top-ups and withdrawals use the system wallet of the currency as the other side.

### Source of Truth

- The ledger is the financial source of truth.
- `wallets.balance` is a cached value.
- Wallet balances must reconcile with ledger entries.
- `transaction_participants` is a read copy. Each row must match the ledger entry of its wallet in direction and `balance_after`, and its `created_at` must equal the transaction's.

### Concurrency Control

- Wallets use optimistic locking through `@Version`.
- Transfers lock both wallets in ID order to avoid deadlocks.

### Idempotency

- Money-moving endpoints require an `Idempotency-Key` header.
- Same key and same request return the stored response.
- Same key with a different request result in a conflict.

## 5. Migrations

### Naming

Migration files must follow:

```text
V{n}__{description}.sql
```

Rules:
- Use uppercase `V`.
- Use two underscores.
- Numbers must be sequential.
- Never reuse a migration number.

### Migration Principles

- A migration contains only the new change, never a copy of previous migrations.
- Never edit an applied migration.
- Never delete applied migrations.
- Write the migration first, then update the corresponding entity.
- Hibernate `ddl-auto: validate` must pass after migrations.

### Adding NOT NULL Columns

When adding a `NOT NULL` column to a table containing existing data:

1. Add the column with a default, or add it as nullable.
2. Backfill existing records.
3. Apply the `NOT NULL` constraint.

V5 and V7 follow this rule.

### Local Development Exception

An unpushed migration may be edited, provided the local database is reset afterward.