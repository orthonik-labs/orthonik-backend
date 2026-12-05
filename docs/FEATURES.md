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