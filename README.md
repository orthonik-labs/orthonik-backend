# Orthonik

A fintech wallet and payments backend built as a modular monolith with Spring Boot and PostgreSQL.

Users hold wallets in more than one currency, top up, withdraw and send money to each other. Every movement is recorded in an immutable double-entry ledger, so the books always balance. The project is built to stay correct under concurrent requests: no overspending, no deadlocks, and no duplicate transfers when a client retries.

> Portfolio project. The payment provider and the bank are simulated by mock adapters. No real money moves.

## Features

- **Accounts and sessions:** registration, login, short-lived JWT access tokens, rotating refresh tokens in an HttpOnly cookie, logout.
- **Wallets:** one wallet per currency (`BDT`, `USD`) per user, with paginated listing.
- **Money movement:** top-up, withdrawal and peer-to-peer transfer, each recorded as a balanced debit and credit pair in an append-only ledger.
- **Idempotency:** every money-moving request needs an `Idempotency-Key`, so a retry or a parallel duplicate runs only once.
- **Limits:** a per-transaction limit and a daily limit per currency and type, plus an endpoint showing what is left for today.
- **History and statements:** filtered transaction history, and downloadable CSV or PDF statements with a running balance.

## Tech stack

Java 25, Spring Boot 4 (WebMVC), Spring Security 7, Spring Data JPA / Hibernate, PostgreSQL, Flyway, MapStruct, Lombok, Springdoc (OpenAPI), OpenPDF, JUnit 5, Mockito, AssertJ, Testcontainers, k6 (load testing), Maven.

## Architecture

A modular monolith. Each module owns its data and talks to other modules only through their services, using DTOs and commands. This keeps the option of splitting into services later.

```
com.orthonik.backend
├── common                  shared error format, pagination
├── infrastructure/security JWT configuration, security filter chain
└── modules
    ├── user                accounts and account status
    ├── identity            registration, login, JWT and refresh tokens
    ├── wallet              wallets, balances, locking of wallet rows
    ├── ledger              append-only double-entry entries
    └── transaction         top-up, withdrawal, transfer, idempotency,
                            limits, history, statements
```

## How a transfer works

Each request runs in one database transaction:

1. Claim the idempotency key. A stored response is returned at once.
2. Read the user's current status from the database, not from the token.
3. Lock both wallet rows in a fixed order, then check status and balance.
4. Update both balances and check the limits.
5. Save the transaction, then one `DEBIT` and one `CREDIT` ledger entry.
6. Save the history rows, then store the response under the idempotency key.

If any step fails, everything is rolled back. A rejected request leaves no trace and can be retried with the same key.

## Engineering highlights

| Problem | Solution |
|---|---|
| Two requests spending the same money | Pessimistic row locks, with the balance checked after the lock |
| Deadlock between A to B and B to A transfers | Wallets are always locked in the same id order, with a 3-second lock timeout that returns 409 |
| A retry or parallel duplicate moving money twice | `Idempotency-Key`, a SHA-256 request hash, stored responses, and a PostgreSQL advisory lock for requests still in progress |
| Editing financial history | Ledger entries are append-only, enforced by a database trigger |
| Top-ups and withdrawals have only one user wallet | One system wallet per currency is the other side, so debits always equal credits |
| Rounding errors with money | `NUMERIC(19,4)` and `BigDecimal`, and amounts are JSON strings |
| Negative balances and bad data | Database `CHECK` and unique constraints, as a second guard behind the code |
| A stolen refresh token | Rotation on every use, only a SHA-256 hash stored, and reuse of an old token revokes the whole session |
| History needs data from several modules | A `transaction_participants` table, written in the same transaction as the money, gives exact and fast pages without cross-module joins |
| Spreadsheet formula injection in statements | Cells that start with `=`, `+`, `-` or `@` are neutralised |

## API overview

All routes are under `/api/v1`. Money-moving routes need an `Idempotency-Key` header.

| Method and route | Purpose |
|---|---|
| `POST /auth/register` | Create an account |
| `POST /auth/login` | Log in. Returns an access token and sets the refresh cookie |
| `POST /auth/refresh` | Get a new access token and rotate the refresh token |
| `POST /auth/logout` | End the session |
| `GET /auth/me` | The signed-in user |
| `POST /wallets` | Open a wallet in a currency |
| `GET /wallets` | List your wallets (paginated) |
| `GET /wallets/{id}` | View one of your wallets |
| `POST /top-ups` | Add money from a simulated source |
| `POST /withdrawals` | Withdraw to a simulated bank account |
| `POST /transfers` | Send money to another user's wallet of the same currency |
| `GET /limits` | Limit, used and remaining per currency and type |
| `GET /transactions` | Your history, with date, type, status and currency filters |
| `GET /statements` | A CSV or PDF statement for one currency and period |

Errors use one JSON format with a stable `code`, for example `INSUFFICIENT_FUNDS` or `DAILY_LIMIT_EXCEEDED`. Interactive API docs are available through Springdoc (Swagger UI) while the application runs.

## Getting started

### Requirements

- Java 25
- Docker (for PostgreSQL, and for the integration tests through Testcontainers)

### Run it

1. Start PostgreSQL, for example:
   ```bash
   docker run --name orthonik-db -e POSTGRES_PASSWORD=change-me -e POSTGRES_DB=orthonik_db \
     -p 5432:5432 -d postgres:18
   ```
2. Create a `.env` file (never commit it) with `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME` and `DB_PASSWORD`, plus the JWT signing secret (at least 32 bytes; see `application.yml` for the variable name).
3. Start the application. Flyway creates the schema on the first start:
   ```bash
   ./mvnw spring-boot:run
   ```
4. The API is at `http://localhost:8080/api/v1`.

## Testing

```bash
./mvnw clean verify
```

- **Unit tests** with JUnit 5 and Mockito.
- **API integration tests** against a real PostgreSQL in Docker (Testcontainers), with the real Flyway schema and the full security filter chain.
- **Concurrency tests** for the cases that matter most: parallel withdrawals cannot overspend, opposite-direction transfers do not deadlock, and parallel requests with one idempotency key create one transaction.
- Money tests also check that every transaction is balanced, and that wallet balances and history rows match the ledger.

### Load test

A k6 script in `loadtest/` drives the API with many concurrent users and checks that money stays correct. It runs outside the Maven build, against a running application.

Results from one developer laptop, with the application, database and k6 on the same machine:

| Concurrent users | Transfers in 60 s | Transfer p95 | Transfer p99 | Server errors |
|---|---|---|---|---|
| 100 | 70,221 (about 1,170 per second) | 162 ms | 181 ms | 0 |
| 200 | 67,952 (about 1,130 per second) | 338 ms | 369 ms | 0 |

In every run: exactly 10 of 100 racing requests succeeded against a wallet funded for 10, one transaction was created per idempotency key under parallel requests, and the total across all test wallets was unchanged afterwards. Going from 100 to 200 users did not raise throughput, so the limit on this machine is about 1,100 to 1,200 transfers per second. The cause has not been investigated.

These numbers are from a local setup and are not a capacity claim.

## Known limitations

- The payment source and the bank are mocks that run inside the database transaction. Real providers would need a pending state and compensation.
- Every top-up and withdrawal in one currency waits on the same system wallet row, so volume is limited by that design.
- PDF statements use a built-in font, so non-Latin characters print as `?`. PDFs are capped at 5,000 rows. CSV has no cap.
- Roles are stored and carried in the token, but no endpoint uses `MERCHANT` or `ADMIN` yet.
- No email verification, password reset, login rate limiting or admin tools.
- An access token cannot be revoked before it expires (15 minutes).
- No reversals, refunds or fees. `GET /transactions/{id}` is not built yet.

## Roadmap

Merchants and signed webhooks, fraud rules, admin tools, settlement and notifications. Technical work planned: Redis, RabbitMQ, Docker deployment and a CI/CD pipeline.

## Project documents

Context, architecture, database design and API conventions are kept in short Markdown files in the repository, and `FEATURES.md` records each finished feature: what it does, how it works, the decisions behind it, how it was tested, and what is not done yet.

## Author

Md. Sakib Hosen. [GitHub](https://github.com/chatok-jnr) · [LinkedIn](https://linkedin.com/in/chatok-junior)
