# Orthonik — Implemented Features

One section per finished feature. Records what was built, how it works, what was hard, and what is not done.

## 1. Wallet management (SRS 3.2)

Completed December 2026. Module: `modules/wallet`.

### What it does

A signed-in user can open one wallet per currency (`BDT`, `USD`), list their wallets and view one.

| Endpoint | Success | Errors |
|---|---|---|
| `POST /api/v1/wallets` | 201 with `Location` | 400, 401, 409 `WALLET_ALREADY_EXISTS` |
| `GET /api/v1/wallets` | 200, paginated | 401 |
| `GET /api/v1/wallets/{id}` | 200 | 401, 404 `WALLET_NOT_FOUND` |

### How it works

Create:
1. The JWT is verified and the user id is taken from the token, never from the request.
2. The request is validated; an unknown currency is rejected with 400.
3. The controller sends a `CreateWalletCommand` to the service.
4. The service inserts an `ACTIVE` wallet with a zero balance and flushes at once.
5. A violation of `uq_wallet_user_currency` becomes a 409. Other integrity errors are not swallowed.
6. A response DTO is returned, with the balance as a string.

Read: queries always filter by the user id. Lists default to newest first, size is capped at 100, and only `createdAt` and `currency` can be sorted.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| Two simultaneous requests could create duplicate wallets | Database unique constraint, translated to a 409 | A "check, then insert" in code has a race condition |
| One user reading another's wallet | Lookup by wallet id and user id; 404 for both missing and foreign | Authorizes per resource and does not reveal that the wallet exists |
| Precision loss with money | `NUMERIC(19,4)`, `BigDecimal`, JSON strings | Floating point cannot hold decimal amounts exactly |
| Negative balances | Database `CHECK (balance >= 0)` | Holds even if application code has a bug |
| Invalid currencies | Java enum, plus a database `CHECK` in `V3` (TO CONFIRM) | Rejected at the API and in the database |
| Coupling between modules | `userId` stored as a UUID, DTOs and commands at the boundary | Wallet does not depend on the `User` entity |
| Unbounded or unsafe list queries | Page size cap and sort field allow-list | Limits load and avoids errors from unknown fields |

### Testing

All pass. They run against a real PostgreSQL through Testcontainers, with the Flyway schema and the security filter chain.

- 9 API integration tests: creation, one wallet per currency, duplicate, unsupported and missing currency, own wallet, another user's wallet, list ownership and order, page size cap, missing token.
- 1 concurrency test: 8 simultaneous create requests give exactly one 201, seven 409s and one row.

Create, get and get by id were also checked by hand in Postman.

### Not done yet

- No balance changes: top-up, withdraw and transfer are SRS 3.3.
- `@Version` (optimistic locking) is mapped but not yet exercised by any update.
- Frozen and closed statuses exist, but nothing sets or enforces them.

### CV bullet candidates

- Built a multi-currency wallet API with Spring Boot and PostgreSQL, with JWT authentication and per-resource authorization.
- Prevented duplicate wallets under concurrent requests using a database unique constraint, verified by a concurrency test.
- Wrote integration tests against real PostgreSQL with Testcontainers, covering authorization, validation and race conditions.

Do not claim money transfers, double-entry ledger, idempotency or locking until those features are built and tested.

## Template for the next feature

### N. Name (SRS x.y)

What it does · How it works · Engineering decisions · Testing · Not done yet · CV bullet candidates