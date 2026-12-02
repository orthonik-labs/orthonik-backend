# Orthonik — Project Context

Orthonik is a fintech wallet and payments backend (portfolio project, repo `orthonik-backend`). Modular monolith.

Users hold wallets in multiple currencies, top up, withdraw, and transfer money. Later, merchants accept payments and receive signed webhooks. Every money movement is recorded in an immutable double-entry ledger.

## Stack

Java 25, Spring Boot 4.2.0 (WebMVC), Maven (`./mvnw`), PostgreSQL, Spring Data JPA / Hibernate, Flyway, Spring Security, Validation, Actuator, Lombok, MapStruct, Springdoc, JUnit 5, Mockito, MockMvc.
Base package: `com.orthonik.backend`. Planned later: Redis, RabbitMQ, Docker, Testcontainers.

## Current status (update after each work session)

- Done: project setup; Flyway V1 with the 5 core tables.
- Next: entities and repositories.
- Not built: auth, wallet/transfer APIs, ledger logic, idempotency handling.

## MVP scope

Register/login (JWT access + refresh token, roles USER/MERCHANT/ADMIN), wallets, top-up, withdraw, transfer, ledger, idempotency, transaction history, transfer limits.
Later: merchants and webhooks, fraud rules, admin tools, settlement, notifications.

## Conventions

- Config in `application.yml`; secrets from environment variables (`.env`, never committed): `DB_HOST`, `DB_PORT`, `DB_NAME` (default `orthonik_db`), `DB_USERNAME`, `DB_PASSWORD`.
- Hibernate `ddl-auto: validate`. Flyway owns the schema.
- Controllers are thin, logic lives in services, API uses DTOs mapped with MapStruct.
- Lombok on entities: no `@Data`; be careful with `equals`, `hashCode`, `toString` on relationships.
- Passwords hashed with BCrypt or Argon2. Authorize at the resource level (users only touch their own wallets).
- Tests: unit tests for business logic, MockMvc for controllers, concurrency tests for transfers.