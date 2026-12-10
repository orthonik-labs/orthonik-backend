# Orthonik — Implemented Features

One section per finished feature. Records what was built, how it works, what was hard, and what is not done.

## 1. User accounts and registration (SRS 3.1, FR-1)

Completed December 2026. Modules: `modules/user` and `modules/identity` (registration), on top of shared foundations in `common` and `infrastructure/security`.

### What it does

A visitor can register with an email, a password and a full name. A signed-in user can read their own account.

| Endpoint | Success | Errors |
|---|---|---|
| `POST /api/v1/auth/register` | 201 with the new user (no password data) | 400 `VALIDATION_FAILED`, 400 `PASSWORD_TOO_LONG`, 409 `EMAIL_ALREADY_EXISTS` |
| `GET /api/v1/auth/me` | 200 | 401 |

The user module also offers internal operations to other modules (create a user, find by id or email, fetch login credentials). These are not public endpoints.

### How it works

Register:
1. The request is validated: valid email (max 255), full name (not blank, max 150), password of 8 to 72 characters.
2. The password is also checked to be at most 72 bytes in UTF-8.
3. The identity module hashes the password with BCrypt.
4. Identity sends a `CreateUserCommand` (email, hash, name) to the user module. The raw password never leaves identity.
5. The user module trims and lowercases the email, checks it is free, and inserts the user with role `USER` and status `ACTIVE`, flushing at once.
6. A violation of the unique email constraint becomes a 409. Other errors are not swallowed.
7. A `UserResponse` DTO is returned (id, email, name, role, status, created time). It has no password field.

### Foundations built with this feature

- Versioned database schema with Flyway; Hibernate only validates it (`ddl-auto: validate`).
- One error format for the whole API: a base `ApiException`, an `ApiError` body, and a single global handler. Security errors (401, 403) use the same format.
- Stateless Spring Security configuration with a BCrypt password encoder.
- Test setup with Testcontainers (real PostgreSQL in Docker) and a separate test configuration.
- Short project docs (context, architecture, database, API, AI instructions) so AI assistants follow the same structure.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| Two simultaneous registrations with the same email | Unique constraint on `users.email`, `saveAndFlush`, and a translation to 409 | A "check, then insert" in code has a race condition. The database is the real guard |
| `A@x.com` and `a@x.com` counted as different users | Email is trimmed and lowercased before the check and the insert | The database unique constraint is case sensitive |
| Password exposure | BCrypt hash only; the user module never sees the raw password; the hash is never in any response; classes that hold secrets have a `toString` that hides them | Limits leaks through logs, responses and module boundaries |
| BCrypt only uses the first 72 bytes | Byte-length check, rejected with 400 `PASSWORD_TOO_LONG` | `@Size` counts characters. A 25-character Bengali password is 75 bytes and would be silently cut |
| Coupling between modules | Identity talks to the user module only through its service, using DTOs and commands. Login data comes as a separate `UserCredentials` record | The hash never sits in the normal response DTO, and identity does not depend on the `User` entity |
| Inconsistent or leaky errors | One handler for validation, conflicts, security and unexpected errors. A 500 returns a generic message; the real error is only logged | Clients get one predictable format and no internal details |
| Bad data reaching the database | `CHECK` constraints on role and status, `NOT NULL` and unique rules, status and role stored as text with a check instead of native enums | Integrity holds even if application code has a bug, and allowed values can be changed with a normal migration |
| Newer framework versions (Spring Boot 4, Security 7, Jackson 3, Testcontainers 2) | Adapted to the new packages and APIs, and wrote them into the project docs | AI assistants default to Boot 3 code; the docs stop that |

### Testing

Unit tests use Mockito. Integration tests use real PostgreSQL through Testcontainers with the Flyway schema and the full security filter chain. (TO CONFIRM: counts and results from `./mvnw clean verify`.)

- User service: normalization, duplicate email, and a simulated race that is caught by the constraint.
- Integration: the database itself rejects a duplicate email, lookups ignore case, an unknown id gives 404.
- Registration end to end: 201 with no password fields, a stored BCrypt hash that matches the password and is not the password, 409 for the same email in a different case, 400 and no row for invalid input.
- Controller tests: validation errors name the field, password and hash never appear in a response.
- Password rule: 72 bytes accepted, a short Bengali password over 72 bytes rejected.

### Not done yet

- No email verification and no password reset or change.
- No rate limiting on registration.
- No profile update endpoint.
- Admin user management (freeze, close, change role) is not built.

### CV bullet candidates

- Built user registration with Spring Boot and PostgreSQL: BCrypt hashing, case-insensitive unique emails enforced by the database, and a single consistent JSON error format across the API.
- Kept modules separate by passing DTOs and commands between them, so the authentication module never touches user entities or password hashes outside login.

## 2. Authentication: login, JWT and refresh-token sessions (SRS 3.1, FR-2 and FR-3)

Completed December 2026. Module: `modules/identity`, with security configuration in `infrastructure/security`. Database: `V2` migration for `refresh_tokens`.

### What it does

A user logs in and gets a short-lived access token in the response body and a long-lived refresh token in an HttpOnly cookie. The access token is sent on every request. The refresh token gets a new access token without logging in again, and is replaced on every use. Logout ends the session.

| Endpoint | Success | Errors |
|---|---|---|
| `POST /api/v1/auth/login` | 200 with access token in the body, refresh cookie set | 400, 401 `INVALID_CREDENTIALS` |
| `POST /api/v1/auth/refresh` | 200 with a new access token and a new cookie | 401 `INVALID_REFRESH_TOKEN` (cookie cleared) |
| `POST /api/v1/auth/logout` | 204 always, cookie cleared | none |
| `GET /api/v1/auth/me` | 200 | 401 |

Token settings: access token is a signed JWT (HS256) valid for 15 minutes; refresh token is valid for 7 days without use and for at most 30 days in total.

### How it works

Login:
1. The request is validated.
2. Spring Security checks the email and password (BCrypt) and the account state through a custom `UserDetailsImpl`. A frozen account is treated as locked and a closed one as disabled.
3. Any failure gives the same 401 `INVALID_CREDENTIALS`.
4. A new session starts: a random refresh token is created and only its SHA-256 hash is stored, with a new family id.
5. The access token is signed with the user id, email and role.
6. The response has the access token in the body and the refresh token only in the cookie (`HttpOnly`, `Secure`, `SameSite=Strict`, limited to `/api/v1/auth`), with `Cache-Control: no-store`.

Using the access token: Spring's resource server checks the signature, expiry and issuer. A converter builds the signed-in user from the token claims, so there is no database lookup per request. Controllers receive it with `@AuthenticationPrincipal`.

Refresh:
1. The cookie value is hashed and the token row is found and locked.
2. A token that is not `ACTIVE` (already used or revoked) means a replay: the whole session (family) is revoked and the request fails.
3. An expired token fails.
4. The old token is saved as `ROTATED` and flushed, then a new `ACTIVE` token is inserted in the same family, keeping the original session limit.
5. The user is read again. A frozen or closed account gets the session revoked and a 401.
6. A new access token and a new cookie are returned. Every failure clears the cookie.

Logout: the session of the presented token is revoked (even if that token was already replaced), the cookie is cleared, and the response is always 204. It works with an expired access token because it uses the cookie.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| Login errors reveal which emails exist or which accounts are blocked | One generic `INVALID_CREDENTIALS` for wrong password, unknown email, frozen and closed accounts | Prevents account enumeration |
| Stolen refresh token | Rotation on every use, plus reuse detection per session (family): an old token coming back revokes the whole session | A thief and the real user cannot both keep a working session |
| Database leak exposing tokens | Refresh token is 256 random bits and only its SHA-256 hash is stored | A leaked table gives no usable tokens. SHA-256 is enough because the token cannot be guessed |
| Cross-site scripting stealing a long-lived token | Refresh token only in an HttpOnly, Secure, SameSite=Strict cookie limited to the auth path; never in the response body. Access token lives 15 minutes | JavaScript cannot read the refresh token, and the stolen access token expires fast |
| Two refreshes with the same token at the same time | Row lock on the token, plus a partial unique index allowing one `ACTIVE` token per family, plus flush ordering | At most one request wins even under a race; the index is a backstop if code has a bug |
| A theft revoke being undone by the exception that follows it | `noRollbackFor` on the rotation, and the auth service is deliberately not transactional | Otherwise the revoke is rolled back and the thief keeps access |
| Blocked user keeps working | Refresh reads the user again and revokes the session; login rejects locked or disabled accounts | Access ends within one access-token lifetime (15 minutes). This is a known trade-off of stateless tokens |
| A database lookup on every request | JWT carries id, email and role, verified by signature, expiry and issuer | Stateless and fast |
| A token with broken claims causing a 500 | The converter turns bad claims into an invalid-token error | Bad input gives 401, not a server error |
| An old token in the header blocking login | Custom bearer-token resolver that ignores the header on register, login, refresh and logout | A client that always sends its stale token can still log in |
| Endless sessions through constant refreshing | `session_expires_at` caps a login at 30 days | Forces a fresh login even if someone keeps refreshing |
| Secret mistakes | JWT secret from an environment variable, minimum 32 bytes checked at startup, test secret kept separate. Classes holding tokens or secrets hide them in `toString` | Fails fast, and tokens do not end up in logs |
| Hard-to-test time | Injected `Clock` | Expiry is tested with fixed times |
| Coupling between modules | `UserDetailsImpl` is built from `UserCredentials`; `RefreshToken` stores the user id as a plain UUID, not an entity | Identity does not depend on the `User` entity. (Known exception: it uses the `UserRole` and `UserStatus` enums, which are part of the user module's public contract) |

### Testing

Unit tests use Mockito with fixed clocks. Integration tests run the real HTTP layer, security filter chain and PostgreSQL through Testcontainers. (TO CONFIRM: counts and results from `./mvnw clean verify`.)

- Tokens: claims, 15-minute lifetime, expired, wrong secret, wrong issuer, secret shorter than 32 bytes, no password hash inside the token.
- Refresh service: only the hash is stored, old token saved before the new one is inserted, session limit respected, unknown, missing, expired and exactly-expiring tokens rejected, reuse revokes the family.
- Login end to end: valid login, case-insensitive email, token accepted on `/auth/me`, no token 401, and the same generic error for wrong password, unknown email, frozen and closed accounts.
- Token abuse: expired, tampered, garbage and wrongly signed tokens, and tokens with bad claims all give 401. A garbage `Authorization` header does not break login, refresh or logout.
- Refresh and logout end to end: cookie flags, rotation, exactly one active token after repeated refreshes, replay revokes the whole session, another session is not affected, blocked accounts, logout only ends its own session, logout twice and without a cookie.
- Concurrency: two simultaneous refreshes with the same token give exactly one success and one rejection, and no active token is left.
- Checked by hand in Postman: login, refresh and logout (TO CONFIRM: replay and blocked-account steps).

### Not done yet

- Roles are stored and carried in the token, but no endpoint restricts access by role yet (RBAC, SRS FR-4).
- No admin endpoints to freeze or close users or change roles.
- No change password, and no "log out of all devices".
- No cleanup job for expired refresh tokens.
- No login rate limiting or lockout, no email verification, no password reset.
- CORS is not configured, and the API docs (Swagger) are public for development.
- Two refreshes at the same time log the session out by design (strict reuse detection); there is no grace window yet.
- An access token cannot be revoked before it expires (at most 15 minutes).

### CV bullet candidates

- Implemented JWT authentication with Spring Security: short-lived access tokens and rotating refresh tokens in HttpOnly, SameSite=Strict cookies, with hashed storage and reuse detection that revokes a compromised session.
- Handled refresh-token race conditions with row locking, a partial unique index and a multi-threaded integration test against real PostgreSQL.
- Prevented account enumeration with one generic login error, and kept token and password data out of responses and logs.

Do not claim: role-based access control, OAuth2 or OIDC provider, multi-factor authentication, rate limiting, email verification or password reset. None of these are built yet.

## 3. Wallet management (SRS 3.2)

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
| Negative balances | Database `CHECK` on the balance (since `V4`, applies to user wallets only) | Holds even if application code has a bug |
| Invalid currencies | Java enum, plus a database `CHECK` in `V3` | Rejected at the API and in the database |
| Coupling between modules | `userId` stored as a UUID, DTOs and commands at the boundary | Wallet does not depend on the `User` entity |
| Unbounded or unsafe list queries | Page size cap and sort field allow-list | Limits load and avoids errors from unknown fields |

### Testing

All pass. They run against a real PostgreSQL through Testcontainers, with the Flyway schema and the security filter chain.

- 9 API integration tests: creation, one wallet per currency, duplicate, unsupported and missing currency, own wallet, another user's wallet, list ownership and order, page size cap, missing token.
- 1 concurrency test: 8 simultaneous create requests give exactly one 201, seven 409s and one row.

Create, get and get by id were also checked by hand in Postman.

### Not done yet

- No endpoint or admin action sets a wallet to frozen or closed. The statuses are enforced during money movement (section 4).
- Balance changes happen only through money movement (section 4).

### CV bullet candidates

- Built a multi-currency wallet API with Spring Boot and PostgreSQL, with JWT authentication and per-resource authorization.
- Prevented duplicate wallets under concurrent requests using a database unique constraint, verified by a concurrency test.
- Wrote integration tests against real PostgreSQL with Testcontainers, covering authorization, validation and race conditions.

## 4. Money movement and double-entry ledger (SRS 3.3, FR-8 to FR-11)

Completed December 2026. Modules: `modules/transaction`, `modules/ledger`, `modules/wallet`. Database: `V4` (system wallets) and `V5` (`transactions.initiated_by`).

### What it does

A signed-in user can top up a wallet from a simulated source, withdraw to a simulated bank account, and transfer to another user's wallet of the same currency. Every movement creates one transaction and a balanced pair of ledger entries.

| Endpoint | Success | Errors |
|---|---|---|
| `POST /api/v1/top-ups` | 201 with `Location` | 400, 401, 403 `USER_NOT_ACTIVE`, 404 `WALLET_NOT_FOUND`, 409, 422 `WALLET_NOT_ACTIVE` |
| `POST /api/v1/withdrawals` | 201 with `Location` | as top-up, plus 422 `INSUFFICIENT_FUNDS` |
| `POST /api/v1/transfers` | 201 with `Location` | as withdrawal, plus 422 `CURRENCY_MISMATCH`, `SAME_WALLET_TRANSFER`, `RECIPIENT_NOT_ACTIVE` |

All three require an `Idempotency-Key` (section 5) and are subject to limits (section 6). The 409 codes are in section 5, plus `RESOURCE_BUSY` for a lock timeout or deadlock.

Status rules:

| | Can receive | Can send |
|---|---|---|
| Frozen wallet | Yes | No |
| Closed wallet | No | No |
| Frozen or closed user | No | No |

### How it works

Each request runs in one database transaction:
1. The idempotency key is claimed. A stored response is returned at once.
2. The user's current status is read from the database, not from the token.
3. The wallets are resolved. Top-up and withdrawal use the user's wallet and the system wallet of that currency; a transfer uses the source and destination wallets.
4. Both wallet rows are locked in id order.
5. Wallet status and balance are checked, and both balances are updated. For a transfer, the recipient's user status is checked next.
6. Limits are checked.
7. The transaction is saved as `COMPLETED`, with who started it, followed by one `DEBIT` and one `CREDIT` ledger entry with the balance after each.
8. For top-up and withdrawal, the mock payment adapter is called.
9. The response is stored under the idempotency key.

Any failure rolls back everything, so a rejected request leaves no transaction, no ledger entry and no idempotency record.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| A top-up or withdrawal has only one user wallet, but double-entry needs two sides | One system wallet per currency, with no owner and allowed to go negative | Debits always equal credits, and the outside world is visible in the ledger |
| System wallets weakening the safety rules | Database checks: only system wallets have no owner or may be negative; at most one per currency | User wallets still cannot go below zero even with a code bug |
| Two requests spending the same money | `SELECT ... FOR UPDATE` style pessimistic lock, with the balance checked after the lock | A check before locking can pass twice |
| Deadlock between A→B and B→A | One method locks wallets, always in the same id order (Java `UUID` order) | No cycle of waiting is possible between wallet locks. All code must use this method, because PostgreSQL orders UUIDs differently |
| Stale wallet data read before the lock | Only single columns are read before locking, never the entity | An already loaded entity would not be refreshed by the locking query |
| Requests waiting forever on a lock | `lock_timeout` of 3 seconds, mapped to 409 `RESOURCE_BUSY` | The client gets a clear answer and can retry with the same key |
| Editing financial history | Ledger entries are append-only (database trigger and `@Immutable` entity) | Mistakes must be fixed with new entries |
| Transferring to a system wallet | The destination must be a user wallet; otherwise 404 | System wallets are internal |
| Simulated external parties | `PaymentSource` and `BankPayout` interfaces with mock implementations | Real providers can be added behind the same boundary, with changes to the flow (see "Not done yet") |
| Coupling between modules | Transaction calls the wallet, ledger and user services with commands and DTOs | No module uses another module's repository or entity |

### Testing

All pass.

- `WalletMovementServiceTest` (13 unit tests): status rules, funds, ownership, currency mismatch, same wallet, lock order.
- `MoneyMovementApiIntegrationTest` (17 tests, shared with sections 5 and 6): all three movements, rollback on rejection, error codes, ownership, authentication, validation.
- `MoneyMovementConcurrencyTest` (5 tests, shared with sections 5 and 6): parallel withdrawals cannot overspend, opposite-direction transfers do not deadlock, a held lock gives 409 and the retry succeeds.
- Integration and concurrency tests check that transactions are balanced and wallet balances match the ledger.
- Checked by hand: transfer, repeated key, currency mismatch and lock timeout.

### Not done yet

- No transaction history or statement export (SRS 3.5). The `Location` header points to `GET /transactions/{id}`, which does not exist yet.
- External providers are mocks called inside the database transaction. Real ones need a pending state and compensation, because a rollback cannot undo an external payment.
- Every top-up and withdrawal in one currency waits on the same system wallet row. Higher volume needs a different design.
- No reversals, refunds or fees.
- Balanced entries are guaranteed by application code and tests, not by a database constraint.
- No scheduled reconciliation between balances and the ledger.
- Rejected attempts are not recorded.
- The recipient is identified by wallet id only.

### CV bullet candidates

- Built top-up, withdrawal and peer-to-peer transfer on a double-entry ledger with append-only entries, using Spring Boot and PostgreSQL.
- Prevented overspending and deadlocks with pessimistic row locks taken in a fixed order and a lock timeout, verified by multi-threaded tests against real PostgreSQL.
- Wrote tests that check every transaction is balanced and every wallet balance matches the ledger.

Do not claim: real bank or payment gateway integration, saga or outbox patterns, reversals, or load or performance testing.

## 5. Idempotency (SRS 3.4, FR-13 to FR-16)

Completed December 2026. Module: `modules/transaction`. Database: `idempotency_keys` table from `V1`.

### What it does

Every money-moving request carries an `Idempotency-Key`, so a retry cannot move money twice.

| Case | Result |
|---|---|
| Header missing | 400 |
| Key blank or over 100 characters | 400 `INVALID_IDEMPOTENCY_KEY` |
| Same key, same request, already succeeded | The stored original response |
| Same key, different request | 409 `IDEMPOTENCY_KEY_REUSED` |
| Same key, first request still running | 409 `REQUEST_IN_PROGRESS` |

### How it works

1. A non-blocking PostgreSQL advisory lock is taken for the user and key. It is released on commit or rollback.
2. The request is hashed with SHA-256 from the operation type, wallet ids and amount. `100` and `100.00` give the same hash.
3. A stored row with the same hash returns the saved response; a different hash is a conflict.
4. After a successful movement, the key, hash and response are saved in the same database transaction as the money.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| A duplicate arriving mid-processing cannot see the uncommitted key row | `pg_try_advisory_xact_lock` before looking up the key | It returns a conflict at once instead of waiting on the unique constraint |
| A key stuck as "in progress" after a crash | The lock ends with the database transaction, and only completed keys are stored | Nothing needs manual cleanup |
| Money moved but key not saved, or the reverse | Both are written in one transaction | They succeed or fail together |
| One key reused for another operation | The operation type is part of the hash | A top-up key cannot be replayed as a withdrawal |
| Keys of different users colliding | Keys are unique per user | Users cannot see or block each other's requests |

A rejected request stores nothing, so retrying it runs it again and may give a different result.

### Testing

All pass.

- `IdempotencyServiceTest` (6 unit tests): invalid keys, in progress, new key, replay, different payload.
- API integration: replay moves money once, different body is 409, missing header is 400, a rejected request can be retried.
- Concurrency: 8 simultaneous requests with one key create exactly one transaction.

### Not done yet

- Stored keys are never expired or cleaned up.

### CV bullet candidates

- Implemented idempotent money-movement APIs using request hashing, stored responses and PostgreSQL advisory locks, so retries and concurrent duplicates execute only once.

Do not claim exactly-once delivery or distributed idempotency across services.

## 6. Transaction limits (SRS 3.3, FR-12)

Completed December 2026. Module: `modules/transaction`. Database: `V5`.

### What it does

Top-ups, withdrawals and sent transfers have a per-transaction limit and a daily limit. A user can see what is left for today.

| Currency | Per transaction | Daily, per type |
|---|---|---|
| BDT | 25,000 | 50,000 |
| USD | 250 | 500 |

These are development placeholders, not regulatory figures.

| Endpoint | Success | Errors |
|---|---|---|
| `GET /api/v1/limits` | 200 with limit, used and remaining per currency and type, and the reset time | 401 |

Money movements over a limit fail with 422 `PER_TRANSACTION_LIMIT_EXCEEDED` or `DAILY_LIMIT_EXCEEDED`.

### How it works

- Values and time zone are configured under `app.limits` in `application.yml` and validated at startup.
- Each type has its own daily total per currency. Received transfers do not count.
- The day starts at midnight `Asia/Dhaka`.
- Used amount is the sum of the user's completed transactions of that type and currency since midnight.
- An amount exactly at a limit is allowed.
- If a request has too little balance and is also over a limit, `INSUFFICIENT_FUNDS` is reported first.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| Two requests passing the daily limit together | The check runs after the user's wallet is locked and before the new transaction is saved | Requests for the same currency are checked one at a time |
| Totalling a user's usage without crossing module boundaries | `V5` adds `transactions.initiated_by`, backfilled from the ledger (sender for transfers), with a matching index | One query inside the transaction module |
| What users see differing from what is enforced | The check and `GET /limits` use the same usage method | One source of truth |
| Changing limits without code changes | Configuration properties | A restart is enough |

### Testing

All pass.

- `LimitServiceTest` (5 unit tests): boundaries, midnight in Dhaka, remaining never negative.
- API integration: per-transaction and daily rejection with no money moved, usage shown by `GET /limits`.
- Concurrency: 8 parallel top-ups of 10,000 BDT give exactly 5 successes.

### Not done yet

- Same limits for every user; no per-user or per-role limits.
- No combined daily limit across types, and no weekly or monthly limits.
- No admin endpoint to change limits.

### CV bullet candidates

- Added per-transaction and daily limits that stay correct under concurrent requests, with an API showing the remaining daily allowance.

Do not claim fraud detection or regulatory compliance.

## 7. Transaction history and statements (SRS 3.5, FR-17 and FR-18)

Completed December 2026. Module: `modules/transaction`, with one new method in `modules/user`. Database: `V6` (`transaction_participants`) and `V7` (wallet and balance on each row).

### What it does

A signed-in user can list their own transactions with filters, and download a statement for one currency as CSV or PDF. For a transfer, the sender and the recipient both see it, and each sees who the other person was.

| Endpoint | Success | Errors |
|---|---|---|
| `GET /api/v1/transactions` | 200, paginated, newest first | 400 `VALIDATION_FAILED`, 400 `MALFORMED_REQUEST`, 401 |
| `GET /api/v1/statements` | 200, a CSV or PDF file | 400 `BAD_REQUEST` (missing parameter), 400 `VALIDATION_FAILED`, 400 `MALFORMED_REQUEST`, 401, 422 `STATEMENT_TOO_LARGE` |

History filters (all optional): `from` and `to` (plain dates, Asia/Dhaka, both inclusive), `type`, `status`, `currency`. Each item shows type, status, amount, currency, reference, description, direction from the user's side (`DEBIT` or `CREDIT`), the counterparty's full name and full email, and the time. The counterparty is `null` for top-ups and withdrawals, because the other side is the system.

Statement parameters (all required): `from`, `to`, `currency`, `format` (`csv` or `pdf`). A statement lists every transaction of that currency in the period, oldest first, with the running balance. The period can be at most 366 days.

### How it works

Writing the history rows (inside the money movement, section 4):
1. In the same database transaction as the transaction and its ledger entries, one row per user is saved in `transaction_participants`.
2. A top-up writes one `CREDIT` row and a withdrawal one `DEBIT` row, both with no counterparty. A transfer writes two rows, each pointing to the other user.
3. Each row carries the user's own wallet id and the balance after the movement, copied from the movement result, and the transaction's creation time.

History:
1. The user id comes from the token. The request is checked: `from` not after `to`, currency is 3 letters. The page size is capped at 100 and any `sort` is ignored.
2. The Dhaka dates become UTC instants: `from` is the start of that day, and the upper bound is the start of the day after `to`.
3. One count query and one page query read `transaction_participants` joined to `transactions`, with only the filters that were given, newest first.
4. The counterparties on the page are fetched with one batch call to the user service (at most 100 users).
5. The page is returned as DTOs.

Statement:
1. Everything is validated before the first byte is written, so a bad request still gets a normal JSON error.
2. The upper bound is the earlier of the end of the `to` day and the moment of the request.
3. The rows in the period are counted. A PDF over 5,000 rows is rejected with 422.
4. Opening balance is the balance after the user's last line before the period (zero if there is none). Closing balance is the balance after the last line in the period, or the opening balance if there are none.
5. The headers are set, and the lines are read in batches of 1,000 and written straight to the response, as CSV or as a PDF table.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| "My transactions" needs ledger, wallet and user data, but pages must be exact and fast, and modules must stay separate | `transaction_participants`: one row per user per transaction, owned by the transaction module, written in the same database transaction as the money | One indexed query on tables the module owns gives exact pages and counts. Joining three modules' tables, or stitching three service calls, cannot page efficiently |
| The project may become microservices | History and statements never read ledger or wallet tables. Names and emails come from `UserService.findSummariesByIds` | The user call becomes an API call later. The participants table is already the history read model |
| History data drifting from the ledger | Rows are written once and never updated, in the same database transaction, and tests check each row against its ledger entry | A rolled-back movement leaves no rows, and the ledger stays the source of truth |
| Status changing after the fact | `status` is not copied into the participants table. Names and emails are not copied either | Nothing goes stale, and no personal data is duplicated |
| Recipients not knowing who paid them | Each side of a transfer stores the other user as the counterparty. The response shows full name and full email | A product decision: the recipient must know the sender. The cost is that anyone who sends money learns the sender's email |
| Day boundaries differing between users and the server | Plain dates are read as Asia/Dhaka days, converted to UTC instants with an exclusive upper bound | A transfer at 00:30 on 1 February in Dhaka belongs to 1 February, although it is still 31 January in UTC. Tests cover this boundary |
| Optional filters failing on PostgreSQL (null parameters have no type) | The history query adds a condition only when the filter is given, through an `EntityManager` repository | No null parameter is ever bound. This is a documented exception to "repositories are Spring Data only" |
| A statement needs a running balance, but balances live in the ledger | `V7` adds the wallet id and balance after to each participant row, copied from the movement result at write time | No extra query when writing, and none across modules when reading. `V6` was already pushed, so this is a new migration: add nullable, backfill from the ledger, then `NOT NULL` |
| A balance trail with gaps | A statement has no type or status filters, `currency` is required, and it never reads past the moment of the request | Filters would hide lines and break the running balance. Header figures and rows describe the same set of lines |
| Large exports using too much memory | Rows are read in batches of 1,000 with keyset paging on `(created_at, id)`, behind an iterator. CSV has no row limit | Memory stays flat, and keyset paging stays fast on deep pages |
| PDFs cannot be streamed the same way | The PDF table is built in memory, so a PDF is capped at 5,000 rows (422 `STATEMENT_TOO_LARGE`) | A guard against memory use. Users with more rows use CSV or a shorter period. The cap is my own safeguard, not a requirement |
| Errors after the file starts | Validation and counting happen before the first byte. The file is written directly to the response, not through an async streaming response | Errors still come back as JSON. Writing directly avoids an async dispatch through the stateless security chain |
| Spreadsheet formula injection through names and descriptions | A text cell starting with `=`, `+`, `-`, `@`, tab or CR gets a leading `'`. Cells with commas, quotes or line breaks are quoted. The file starts with a UTF-8 byte order mark | A user could set their name to a formula that runs when someone else opens a statement. The byte order mark makes Excel show non-Latin names correctly |
| Bad query parameters returning 500 | A handler for `MethodArgumentTypeMismatchException` returns 400 `MALFORMED_REQUEST` | Found while writing this feature: the catch-all handler turned a bad date, an unknown enum value or a bad UUID into `INTERNAL_ERROR` |
| One format to start with, more later | `StatementWriter` per format (CSV, PDF) behind one service | A new format is a new class and an enum value |

### Testing

Unit tests use Mockito. API integration tests run the full HTTP and security layers against real PostgreSQL through Testcontainers. All dates are in 2025, so no test depends on today's date. (TO CONFIRM: full `./mvnw clean verify` result after the `MoneyTestData` cleanup fix.)

- History service (8 unit tests): Dhaka dates to UTC bounds, missing dates, `from` after `to`, currency rules, page cap and ignored sort, counterparty on transfers and none on top-ups.
- History API (11 tests): the sender sees the recipient and the recipient sees the sender (full email), no counterparty on top-ups, newest first, each filter, the Dhaka day boundary, other users' rows never shown, paging, size cap, bad filters, no token.
- Statement service (8 unit tests): date conversion, opening and closing balance, never reading past now, the 366-day edge, bad format and currency, PDF row cap but no CSV cap.
- Statement line iterator (3 unit tests): batches and cursor, one lookup per counterparty, empty statement.
- CSV writer (6 tests): header and byte order mark, rows, empty counterparty cells, formula prefixes, quoting.
- PDF writer (3 tests): valid PDF when empty, no failure on Bengali names or control characters, multi-page output.
- Statement API (7 tests): opening and closing balance from the copied ledger data across periods and currencies, CSV rows oldest first with the running balance, PDF download, another user gets only the header, formula neutralised in a counterparty name, bad requests as JSON, no token.
- User summaries (2 unit tests).
- Money tests (sections 4 to 6): every movement is checked for the right history rows (count, wallet, balance after, counterparty), and rejected, rolled-back and replayed requests must leave none. A consistency check compares every participant row with its ledger entry. This includes the concurrency tests.
- Checked by hand in Postman: history with filters and a CSV statement (TO CONFIRM: PDF).

### Not done yet

- `GET /transactions/{id}` is not built, but money movements return a `Location` header that points to it.
- `FEE` and `REFUND` transactions have no ledger or history shape.
- PDF statements use the built-in Helvetica font, so Bengali and other non-Latin characters print as `?`. They need an embedded font. PDFs have no page numbers or footer.
- PDF statements are capped at 5,000 rows. There is no background job for very large exports.
- `V6` did not backfill old transactions. Anything created before it has no history rows, which is fine for a database that was reset.
- A statement is per currency, not per wallet. A currency the user has no wallet in returns an empty statement with zero balances.
- History is always newest first. There is no search by reference, amount or counterparty.
- Counterparty names are looked up live, so a statement shows a user's current name, not the name at the time.
- The check that history rows match the ledger runs in tests only. There is no scheduled reconciliation.
- The Asia/Dhaka zone is hard-coded in two services, separate from `app.limits`.
- No export audit log and no rate limit on downloads.

### CV bullet candidates

- Built paginated transaction history and CSV and PDF statements with a running balance, using a read model written in the same database transaction as each money movement, so queries stay indexed and exact without joining across modules.
- Streamed large CSV exports in batches with keyset pagination, and protected downloads against spreadsheet formula injection from user-controlled names.
- Kept module boundaries strict, with no cross-module table reads, so history can move into its own service later.
- Tested history and statements against real PostgreSQL with Testcontainers, including time-zone day boundaries and a check that every history row matches its ledger entry under concurrent transfers.

Do not claim: background or queued report generation, streaming PDF, search or analytics, bank-grade or regulated statements, or support for non-Latin scripts in PDFs.

## 8. Load and correctness testing with k6 (non-functional, no SRS section)

Completed December 2026. Tool: k6. Script: `loadtest/orthonik-loadtest.js` (TO CONFIRM: committed to the repo, with the run outputs). It is not part of `./mvnw verify`. It is run by hand against a running application and a real PostgreSQL.

### What it does

It drives the real HTTP API with many concurrent virtual users (VUs) and checks that money stays correct while the load rises. It has four parts.

| Part | Load | What must hold |
|---|---|---|
| Spread | 50 users send 1 BDT transfers to each other. 100 or 200 VUs, 60 seconds, no pauses | No 5xx, transfer p95 under 500 ms, p99 under 1,000 ms |
| Hot wallet | 100 transfers of 100 BDT from 20 VUs, all spending one wallet that holds 1,000 BDT | At most 10 succeed (exactly 10 is expected). The rest are rejected |
| Idempotency | 50 batches of 8 parallel requests, each batch with one `Idempotency-Key` | Exactly one transaction per key |
| Money check | After the run, the script reads every test wallet through `GET /wallets` | The total equals the amount funded, and no balance is negative |

### How it works

1. `setup()` registers 50 spread users, one hot user and one sink user, logs each in, opens a BDT wallet and tops it up (10,000 BDT each, 1,000 for the hot user, nothing for the sink). Emails are unique per run, so every run starts with fresh users and fresh daily limits.
2. The three scenarios run one after another: spread first, then the hot wallet, then idempotency. The hot wallet test is not run under the spread load.
3. Every request carries its own `Idempotency-Key`, except the idempotency batches, which share one.
4. Thresholds fail the run on any server error, on p95 or p99 over the limits, on more than 10 hot-wallet successes, on any idempotency violation, and on more than 1% unexpected HTTP failures.
5. `teardown()` adds up every test wallet and prints PASS or FAIL.

Run: set `MODE` (`smoke` for a tiny check, `full` for the real test) and `SPREAD_VUS` at the top of the script, then `k6 run loadtest/orthonik-loadtest.js`.

### Results

Local run: the application, PostgreSQL and k6 all ran on one developer laptop (TO CONFIRM: CPU, RAM, connection pool size). The numbers are for comparing runs, not for capacity planning.

| Run | Users | VUs | Transfers committed | Transfers per second (load window) | p95 | p99 | Max |
|---|---|---|---|---|---|---|---|
| Ramp, 110 s | 20 | 10 to 40, with a 0 to 100 ms pause | 37,945 | not measured | 18.62 ms | 27.68 ms | 82.5 ms |
| Fixed, 60 s | 50 | 100, no pause | 70,221 | about 1,170 | 162.18 ms | 180.51 ms | 425.01 ms |
| Fixed, 60 s | 50 | 200, no pause | 67,952 | about 1,130 | 338.26 ms | 368.88 ms | 773.13 ms |

In all three runs: 0 server errors, 0 unexpected HTTP failures, the money check passed (201,000 BDT with 20 users, 501,000 BDT with 50 users, no negative balance), exactly 10 hot-wallet successes, 0 idempotency violations, and 90 rejected requests (the 90 hot-wallet attempts that could not be afforded).

Going from 100 to 200 VUs did not raise throughput, and latency about doubled. The service slowed down without errors or wrong balances. The cause of the limit was not investigated.

### Engineering decisions

| Problem | Solution | Why |
|---|---|---|
| k6 counts 4xx responses as failures, but rejections are expected under load | `expectedStatuses` allows 2xx, 409 and 422. Only other statuses count as failures | `http_req_failed` then means a real problem |
| Logging in on every iteration measures BCrypt, not the wallet code | Login once per user in `setup()` and reuse the token | The access token lives 15 minutes, and each run is shorter |
| The first version of the script sent about 5% of its transfers from a wallet to itself | The users are now compared by wallet id, not by object | k6 does not keep object identity for data from `setup()`. The API rejected every one of them with 422 `SAME_WALLET_TRANSFER`, which is how the script bug was found |
| k6's summary rate is averaged over the whole run, including setup and idle time | Throughput is committed transfers divided by the 60-second load window | The summary figure understated the real rate |
| Daily and per-transaction limits would block a load test | Each run uses new users, and each user sends about 1,400 BDT in total | Far below the 50,000 BDT daily limit, so no limit rejections |
| Speed numbers mean little if money is wrong | Correctness checks fail the run, and the money check reads every wallet after the load | A fast service that loses money is a failure |

### Testing

- Smoke mode (1 VU, 18 iterations) passed before each full run.
- Three full runs passed all thresholds (table above).
- The correctness checks (exactly 10 hot-wallet successes, one transaction per key, unchanged total) passed in every run.

### Not done yet

- The machine specification and database connection pool size are not recorded. The application, database and k6 share one machine.
- The reason throughput stops growing between 100 and 200 VUs is not investigated.
- No load test for top-ups or withdrawals. Section 4 notes that all of them in one currency wait on the same system wallet row, so they would be slower.
- The `conflicts_409` counter mixes the deliberate duplicates of the idempotency test with any lock timeouts, so it cannot yet show lock contention on its own.
- The money check sums balances through the API. No SQL check compares balances with the ledger after a run.
- No 50-VU run, no soak test (a long constant load) and no spike test.
- The test users are never deleted.
- The script is not run in CI.

### CV bullet candidates

- Load-tested the transfer API with k6 on a local setup (up to 200 concurrent users, about 68,000 transfers in 60 s, about 1,100 transfers/s, p95 338 ms): zero server errors, exactly 10 of 100 racing requests succeeded against a wallet funded for 10, and wallet totals reconciled after every run.

Do not claim: production or cloud capacity, horizontal scaling, results on real infrastructure, or any cause for the throughput limit.

## Template for the next feature

### N. Name (SRS x.y)

What it does · How it works · Engineering decisions · Testing · Not done yet · CV bullet candidates