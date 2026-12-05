# Orthonik — Database Design

PostgreSQL, Hibernate with `ddl-auto: validate`, Flyway owns the schema (`src/main/resources/db/migration/`).

## 1. Tables (MVP)

### users
- `id` (UUID)
- `email` (unique)
- `password_hash`
- `full_name`
- `role`
- `status`
- `created_at`
- `updated_at`

### wallets
- `id` (UUID)
- `user_id` (UUID, nullable for system wallets)
- `type` (`USER`, `SYSTEM`)
- `currency`
- `balance` (cached)
- `status`
- `version` (`@Version`)
- `created_at`
- `updated_at`

Constraints:
- Unique (`user_id`, `currency`) for user wallets.
- System wallets must have `user_id = NULL`.
- User wallets must have a valid `user_id`.
- Wallet type must be either `USER` or `SYSTEM`.

### transactions
- `id` (UUID)
- `type`
- `status`
- `amount`
- `currency`
- `reference` (unique)
- `initiated_by` (UUID, nullable when the transaction is system-initiated)
- `description`
- `created_at`
- `updated_at`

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
- `status`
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

## 2. Applied Migrations

- `V1`: Creates `users`, `wallets`, `transactions`, `ledger_entries`, and `idempotency_keys`.
  - The wallet unique constraint is named `uq_wallet_user_currency`.
  - Application code depends on this constraint name.
- `V2`: Creates `refresh_tokens`.
- `V3` (TO CONFIRM): Adds `chk_wallets_currency` and `chk_transactions_currency`.
  - Currency is restricted to `BDT` and `USD`.
  - Adding a currency requires a new migration and a corresponding Java enum update.
- `V4`: Adds `type` to `wallets` (`USER`, `SYSTEM`) and allows `user_id` to be NULL for system wallets.
- `V5`: Adds `initiated_by` to `transactions`.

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

The existing V1 migration predates these naming conventions and contains unnamed constraints. Apply the naming conventions to all new database objects.

### Indexing
- Add indexes only for actual query patterns.
- Avoid redundant indexes when a unique constraint or composite index already covers the query.

### Deletion
- Never use cascading deletes on financial records.

## 4. Ledger and Money Safety

### Append-Only Ledger

- `ledger_entries` is append-only.
- A database trigger blocks `UPDATE` and `DELETE`.
- Mistakes must be corrected through reversing entries, never by modifying existing ledger records.

### Double-Entry Bookkeeping

- Each ledger entry belongs to one wallet and has one direction (`DEBIT` or `CREDIT`).
- For every transaction, total debits must equal total credits.

### Source of Truth

- The ledger is the financial source of truth.
- `wallets.balance` is a cached value.
- Wallet balances must reconcile with ledger entries.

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

### Local Development Exception

An unpushed migration may be edited, provided the local database is reset afterward.