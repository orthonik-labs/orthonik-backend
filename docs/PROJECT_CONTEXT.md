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

- Done: project setup; Flyway V1 with the 5 core tables; `user` module (`User` entity, `UserRepository`, `UserService`: `createUser`, `getById`, `getByEmail`, `findCredentialsByEmail`); global exception handling; `SecurityConfig` (stateless, BCrypt `PasswordEncoder`, JSON 401/403); Testcontainers integration test setup.
- Next: `identity` module: register, then login (JWT) and refresh tokens (needs a `V2` migration for `refresh_tokens`).
- Not built: JWT filter (so every non-public endpoint returns 401 for now), wallet/transfer APIs, ledger logic, idempotency handling.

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
- `src/test/resources/application.yml` replaces the main one during tests, so tests do not need `.env`.
- Concurrency tests are required for transfers.
- Use literal values in tests; extract a private helper only for repeated setup noise.