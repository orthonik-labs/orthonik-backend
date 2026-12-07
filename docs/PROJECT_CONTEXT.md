# Orthonik — Project Context

Orthonik is a fintech wallet and payments backend (portfolio project, repo `orthonik-backend`). Modular monolith.

Users hold wallets in multiple currencies, top up, withdraw, and transfer money. Later, merchants accept payments and receive signed webhooks. Every money movement is recorded in an immutable double-entry ledger.

## Stack

Java 25, Spring Boot 4.2.0 (WebMVC), Maven (`./mvnw`), PostgreSQL, Spring Data JPA / Hibernate, Flyway, Spring Security, Validation, Actuator, Lombok, MapStruct, Springdoc, OpenPDF (`com.github.librepdf:openpdf` 2.0.3, package `com.lowagie.text`, for PDF statements), JUnit 5, Mockito, AssertJ, Testcontainers.
Base package: `com.orthonik.backend`. Planned later: Redis, RabbitMQ, Docker deployment.

## Spring Boot 4 notes (do not assume Boot 3 code)

- This is Spring Boot 4 / Spring Framework 7 / Spring Security 7 / Hibernate 7 / Jackson 3.
- Jackson 3 classes are in `tools.jackson.*` (for example `tools.jackson.databind.json.JsonMapper`; there is no `ObjectMapper` bean). Jackson annotations are still `com.fasterxml.jackson.annotation.*`.
- Testcontainers 2: `org.testcontainers.postgresql.PostgreSQLContainer` (not `org.testcontainers.containers`).
- Boot 4 moved many auto-configuration and test classes into new packages. If you are unsure of an import, say so and ask me to check, instead of guessing a Boot 3 import.

## Current status (update after each work session)

- Done: project setup, `user`, `identity` (JWT auth), global exception handling, Testcontainers.
- Done: `wallet` module (SRS 3.2).
- Done: money movement and idempotency (SRS 3.3, 3.4): top-up, withdrawal, transfer, ledger.
  Unit, API integration and concurrency tests pass.
- Done: daily and per-transaction limits, `GET /limits`.
- Done: transaction history and statement export (SRS 3.5): `GET /transactions` (FR-17) and `GET /statements` as CSV and PDF (FR-18). Unit, API integration and concurrency tests cover them.
- Migrations: V1 to V7. V4 adds system wallets, V5 adds `transactions.initiated_by`, V6 creates `transaction_participants`, V7 adds `wallet_id` and `balance_after` to it. Next is V8.
- Not started: merchants and webhooks, fraud rules, admin tools, settlement, notifications (each needs an SRS section first).
- TO CONFIRM: whether SRS 3.1 (FR-1 to FR-4) is fully finished and tested. Role-based access (FR-4) has roles in the token, but no endpoint uses MERCHANT or ADMIN yet.

## Known gaps

- `GET /transactions/{id}` is not built, but money-movement responses send a `Location` header that points to it.
- `FEE` and `REFUND` transactions have no ledger or participant shape.
- PDF statements use Helvetica, so non-Latin characters (for example Bengali) print as `?`. Fixing it needs an embedded font.
- PDF statements are capped at 5,000 rows. CSV has no cap.
- The Asia/Dhaka zone is hard-coded in `TransactionHistoryService` and `StatementService`, separate from `app.limits`. TO CONFIRM whether the limits class exposes the zone, so it can be shared.
- `TransactionHistoryRepository` uses `EntityManager` to add optional filters. It is a documented exception to "repositories are Spring Data only".
- `transaction_participants` has foreign keys to `users` and `wallets`. They must be dropped if the project is split into services.

## Money rules

- One system wallet per currency is the other side of top-ups and withdrawals; it may go negative.
- Lock wallets only through `WalletMovementService` (Java UUID order). `lock_timeout` is 3s.
- Frozen wallet: can receive, cannot send. Closed wallet: neither.
- Frozen or closed users cannot move or receive money. They can still read history and statements.
- Rejected requests save nothing, so the same idempotency key can be retried.
- Limits are per user, currency and type, reset at midnight Asia/Dhaka (`app.limits`).
- Mock payment adapters run inside the DB transaction; real providers need a pending state.
- Every movement writes its `transaction_participants` rows in the same `@Transactional` method as the transaction and ledger entries (top-up and withdrawal: 1 row; transfer: 2 rows). They carry the user's wallet id and `balance_after`, copied from the ledger result.
- History and statements read only `transaction_participants` joined to `transactions`, plus `UserService.findSummariesByIds` for counterparties. They never read ledger or wallet tables.
- Date filters are plain dates in Asia/Dhaka, converted to UTC instants with an exclusive upper bound.

## Shared code reference

### Current user (controllers)

```java
@GetMapping("/{id}")
public WalletResponse getById(@PathVariable UUID id,
                              @AuthenticationPrincipal UserDetailsImpl principal) {
    return walletService.getById(id, principal.getId());
}
```

- `UserDetailsImpl` is in `modules.identity.security`. `getId()` returns `UUID`, `getRole()` returns `String` (no `ROLE_` prefix), `getUsername()` returns the email. Authority is `ROLE_<role>`.
- Pass only the `UUID` to services. Take the user id from the token, never from the request. Query owned resources by both ids (`findByIdAndUserId`).
- `JwtPrincipalConverter` builds the principal from the claims `sub`, `email`, `role` with no database lookup, so `getPassword()` is null.
- So a user who is frozen or closed keeps access until the access token expires. Money-moving services must check current status.
- `JwtService`: `generateAccessToken(UserDetailsImpl)`, `accessTokenTtl()`. HS256. Also present: `JwtConfig`, `JwtProperties`.
- `UserDetailsImpl.fromClaims(UUID id, String email, String role)` is public (used in tests).

### Errors

```java
public class WalletNotFoundException extends ApiException {
    public WalletNotFoundException() {
        super(HttpStatus.NOT_FOUND, "WALLET_NOT_FOUND", "Wallet not found");
    }
}
```

- `common.exception.ApiException(HttpStatus status, String code, String message)` is abstract, with `getStatus()` and `getCode()`.
- `common.exception.GlobalExceptionHandler` builds `common.response.ApiError`. Shape and codes: `API_CONVENTIONS.md`.
- It also maps `MethodArgumentTypeMismatchException` to `400 MALFORMED_REQUEST`.
- For 422 use `HttpStatus.UNPROCESSABLE_CONTENT`.

### Pagination

`common.response.PageResponse<T>(content, page, size, totalElements, totalPages)`, built with `PageResponse.from(Page<T>)`. The service caps size at 100, allows only listed sort fields and defaults to `createdAt` descending (see `WalletService`). `TransactionHistoryService` caps the size and ignores sort (always newest first).

### Users

- `User` (`modules.user.entity`): `id` UUID, `email`, `passwordHash`, `fullName`, `role` (`UserRole`: USER, MERCHANT, ADMIN), `status` (`UserStatus`: ACTIVE, FROZEN, CLOSED), `createdAt`, `updatedAt` (`Instant`).
- `UserService`:
  - `createUser(CreateUserCommand)` returns `UserResponse`
  - `getById(UUID)` and `getByEmail(String)` return `UserResponse` (it has `status()`; other modules compare `status().name()` so they do not import `user.entity`)
  - `findCredentialsByEmail(String)` returns `Optional<UserCredentials>` (id, email, passwordHash, role, status)
  - `findSummariesByIds(Collection<UUID>)` returns `List<UserSummary>` (id, fullName, email); unknown ids are skipped

### Wallets

- `Wallet`: `userId` is a plain `UUID` (no `@ManyToOne`), `balance` `BigDecimal`, `@Version`, created with `Wallet.open(userId, currency)`.
- `WalletService`: `create(CreateWalletCommand)`, `list(UUID userId, Pageable)`, `getById(UUID walletId, UUID userId)`.
- `WalletMovementService` (locks wallets in UUID order):
  - `move(MoveFundsCommand)` returns `FundsMovement`
  - `transfer(TransferFundsCommand)` returns `TransferMovement` (`movement()` and `recipientUserId()`)
  - `FundsMovement` has `currency()`, `debitWalletId()`, `debitBalanceAfter()`, `creditWalletId()`, `creditBalanceAfter()`

### Transactions

- `MoneyMovementService` (`modules.transaction.service`): `topUp`, `withdraw`, `transfer`, each `@Transactional` and idempotent. Order inside: claim idempotency key, check user status, move funds, check limits, save `Transaction`, record ledger entries through `LedgerService`, save participant rows, call the payment adapter, store the response.
- `Transaction.completed(initiatedBy, type, amount, currency, reference, description)` is the factory. Types: `TOPUP`, `WITHDRAWAL`, `TRANSFER`, `FEE`, `REFUND`. Statuses: `PENDING`, `COMPLETED`, `FAILED`, `REVERSED`.
- `TransactionParticipant.of(transactionId, userId, walletId, direction, counterpartyUserId, balanceAfter, createdAt)`; `ParticipantDirection` lives in the `transaction` module (not `ledger.entity`).
- `TransactionHistoryService.list(...)` serves `GET /transactions`.
- `StatementService.prepare(...)` validates a statement request and computes opening and closing balance, then `write(summary, outputStream)` writes it with a `StatementWriter`.
- `StatementWriter` has one implementation per format (`CsvStatementWriter`, `PdfStatementWriter`). A new format is a new implementation plus a `StatementFormat` value.
- `StatementLineIterator` reads a statement in keyset batches of 1,000 over `(created_at, id)`.

### Entity pattern

Lombok `@Getter` (no `@Data`), `equals` on id only, `@CreationTimestamp` / `@UpdateTimestamp` with `Instant`, `@Enumerated(EnumType.STRING)`. A `CHAR(n)` column needs `@JdbcTypeCode(SqlTypes.CHAR)`. Write-once tables use `@Immutable` (`LedgerEntry`, `TransactionParticipant`).

## MVP scope

Register/login (JWT access + refresh token, roles USER/MERCHANT/ADMIN), wallets, top-up, withdraw, transfer, ledger, idempotency, transaction history and statements (CSV, PDF), transfer limits.
Later: merchants and webhooks, fraud rules, admin tools, settlement, notifications.

## Conventions

- Config in `application.yml`; secrets from environment variables (`.env`, never committed): `DB_HOST`, `DB_PORT`, `DB_NAME` (default `orthonik_db`), `DB_USERNAME`, `DB_PASSWORD`.
- Hibernate `ddl-auto: validate`. Flyway owns the schema.
- Controllers are thin, logic lives in services, the API uses DTOs mapped with MapStruct.
- Lombok on entities: no `@Data`; be careful with `equals`, `hashCode`, `toString` on relationships.
- Passwords hashed with BCrypt. Authorize at the resource level (users only touch their own wallets and history).
- Business errors: throw a module exception that extends `ApiException`. One global handler builds the response (see `API_CONVENTIONS.md`).
- Module boundaries are strict (the project may split into services later): a module reads another module's data only through its service.

## Testing

- Unit tests: JUnit 5, Mockito (`@ExtendWith(MockitoExtension.class)`), AssertJ. Controller advice and security handlers: MockMvc.
- Integration tests: `@SpringBootTest` + `@Import(TestcontainersConfiguration.class)` + `@Transactional`. They run against a real PostgreSQL in Docker with the real Flyway schema.
- `TestcontainersConfiguration` is in `com.orthonik.backend` (`postgres:18`, `@ServiceConnection`).
- API tests build MockMvc with `MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean("springSecurityFilterChain", Filter.class))`.
- Authenticate with `"Bearer " + jwtService.generateAccessToken(UserDetailsImpl.fromClaims(id, email, "USER"))`; seed rows with `JdbcTemplate`. Example: `WalletApiIntegrationTest`.
- Concurrency tests are not `@Transactional` and clean up their own rows. Example: `WalletCreationConcurrencyTest`.
- Money tests (`MoneyMovementApiIntegrationTest`, `MoneyMovementConcurrencyTest`) are not `@Transactional`. They use `MoneyTestData`: `cleanUp()` truncates `ledger_entries` (the append-only trigger blocks `DELETE`), then deletes `transaction_participants` before `transactions`, so keep that order when adding tables. `assertLedgerConsistent()` and `assertParticipantsConsistent()` check the ledger and the participant rows after every movement.
- History and statement API tests (`TransactionHistoryApiIntegrationTest`, `StatementApiIntegrationTest`) are `@Transactional` and seed rows with `TransactionSeeder`. They use fixed 2025 dates, so they never depend on today's date, and they cover the Asia/Dhaka day boundary.
- `src/test/resources/application.yml` replaces the main one during tests, so tests do not need `.env`.
- Concurrency tests are required for transfers.
- Use literal values in tests; extract a private helper only for repeated setup noise.