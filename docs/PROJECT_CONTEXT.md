# Orthonik — Project Context

Orthonik is a fintech wallet and payments backend (portfolio project, repo `orthonik-backend`). Modular monolith.

Users hold wallets in multiple currencies, top up, withdraw, and transfer money. Later, merchants accept payments and receive signed webhooks. Every money movement is recorded in an immutable double-entry ledger.

## Stack

Java 25, Spring Boot 4.2.0 (WebMVC), Maven (`./mvnw`), PostgreSQL, Spring Data JPA / Hibernate, Flyway, Spring Security, Validation, Actuator, Lombok, MapStruct, Springdoc, JUnit 5, Mockito, AssertJ, Testcontainers.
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
- Migrations: V1 to V5. V4 adds system wallets, V5 adds `transactions.initiated_by`.
- Next: transaction history and statement export (SRS 3.5).
- TO CONFIRM: whether SRS 3.1 (FR-1 to FR-4) is fully finished and tested.

## Money rules

- One system wallet per currency is the other side of top-ups and withdrawals; it may go negative.
- Lock wallets only through `WalletMovementService` (Java UUID order). `lock_timeout` is 3s.
- Frozen wallet: can receive, cannot send. Closed wallet: neither.
- Frozen or closed users cannot move or receive money.
- Rejected requests save nothing, so the same idempotency key can be retried.
- Limits are per user, currency and type, reset at midnight Asia/Dhaka (`app.limits`).
- Mock payment adapters run inside the DB transaction; real providers need a pending state.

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
- For 422 use `HttpStatus.UNPROCESSABLE_CONTENT`.

### Pagination

`common.response.PageResponse<T>(content, page, size, totalElements, totalPages)`, built with `PageResponse.from(Page<T>)`. The service caps size at 100, allows only listed sort fields and defaults to `createdAt` descending (see `WalletService`).

### Users

- `User` (`modules.user.entity`): `id` UUID, `email`, `passwordHash`, `fullName`, `role` (`UserRole`: USER, MERCHANT, ADMIN), `status` (`UserStatus`: ACTIVE, FROZEN, CLOSED), `createdAt`, `updatedAt` (`Instant`).
- `UserService`: `createUser(CreateUserCommand)`, `getById`, `getByEmail`, `findCredentialsByEmail` (returns `UserCredentials`: id, email, passwordHash, role, status). TO CONFIRM: exact signatures.

### Wallets

- `Wallet`: `userId` is a plain `UUID` (no `@ManyToOne`), `balance` `BigDecimal`, `@Version`, created with `Wallet.open(userId, currency)`.
- `WalletService`: `create(CreateWalletCommand)`, `list(UUID userId, Pageable)`, `getById(UUID walletId, UUID userId)`.
- No debit, credit or locking methods yet.

### Entity pattern

Lombok `@Getter` (no `@Data`), `equals` on id only, `@CreationTimestamp` / `@UpdateTimestamp` with `Instant`, `@Enumerated(EnumType.STRING)`. A `CHAR(n)` column needs `@JdbcTypeCode(SqlTypes.CHAR)`.

## MVP scope

Register/login (JWT access + refresh token, roles USER/MERCHANT/ADMIN), wallets, top-up, withdraw, transfer, ledger, idempotency, transaction history, transfer limits.
Later: merchants and webhooks, fraud rules, admin tools, settlement, notifications.

## Conventions

- Config in `application.yml`; secrets from environment variables (`.env`, never committed): `DB_HOST`, `DB_PORT`, `DB_NAME` (default `orthonik_db`), `DB_USERNAME`, `DB_PASSWORD`.
- Hibernate `ddl-auto: validate`. Flyway owns the schema.
- Controllers are thin, logic lives in services, the API uses DTOs mapped with MapStruct.
- Lombok on entities: no `@Data`; be careful with `equals`, `hashCode`, `toString` on relationships.
- Passwords hashed with BCrypt. Authorize at the resource level (users only touch their own wallets).
- Business errors: throw a module exception that extends `ApiException`. One global handler builds the response (see `API_CONVENTIONS.md`).

## Testing

- Unit tests: JUnit 5, Mockito (`@ExtendWith(MockitoExtension.class)`), AssertJ. Controller advice and security handlers: MockMvc.
- Integration tests: `@SpringBootTest` + `@Import(TestcontainersConfiguration.class)` + `@Transactional`. They run against a real PostgreSQL in Docker with the real Flyway schema.
- `TestcontainersConfiguration` is in `com.orthonik.backend` (`postgres:18`, `@ServiceConnection`).
- API tests build MockMvc with `MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean("springSecurityFilterChain", Filter.class))`.
- Authenticate with `"Bearer " + jwtService.generateAccessToken(UserDetailsImpl.fromClaims(id, email, "USER"))`; seed rows with `JdbcTemplate`. Example: `WalletApiIntegrationTest`.
- Concurrency tests are not `@Transactional` and clean up their own rows. Example: `WalletCreationConcurrencyTest`.
- `src/test/resources/application.yml` replaces the main one during tests, so tests do not need `.env`.
- Concurrency tests are required for transfers.
- Use literal values in tests; extract a private helper only for repeated setup noise.