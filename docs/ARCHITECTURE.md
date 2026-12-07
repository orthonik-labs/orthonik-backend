# Orthonik — Architecture

Modular monolith: one Spring Boot app, split into business modules by domain.

## Packages

```text
com.orthonik.backend
├── common/
│   ├── config/      SecurityConfig
│   ├── exception/   ApiException (base), GlobalExceptionHandler
│   └── response/    ApiError (error body), PageResponse
├── modules/
│   ├── identity/    auth, JWT, refresh tokens; security/ holds UserDetailsImpl, JwtService, JwtPrincipalConverter
│   ├── user/        done: entity, repository, service, dto, mapper, exception
│   ├── wallet/      done: create, list, get; balance changes not built
│   ├── transaction/ top-up, withdraw, transfer, idempotency, limits, history, statements (participants read model)
│   ├── ledger/      append-only ledger entries
│   └── notification/ (later)
└── infrastructure/
    └── security/    RestSecurityErrorHandler (TO CONFIRM location)
```

Inside a module, create only what is needed: `controller`, `service`, `repository`, `entity`, `dto`, `mapper`, `exception`.

## Rules

- A module owns its entities and repositories. Other modules call its service only, never its `repository` or `entity` packages.
- Services return DTOs, never entities. Other modules send input as `XxxCommand` records. Example: identity hashes a password and calls `UserService.createUser(CreateUserCommand)`; login calls `UserService.findCredentialsByEmail`, which returns `UserCredentials`.
- No circular dependencies.
- Controllers in any module may use `identity.security.UserDetailsImpl`; `identity` must not depend on those modules.
- Enums that other modules need must not force an import of an `entity` package. Known violation: `identity` imports `user.entity.UserStatus`.
- `common` stays small and never imports from `modules`. No business logic there. `SecurityConfig` gets the JWT converter through Spring's `Converter` interface, never by importing `identity`.
- Do not add modules, layers, or abstractions without a clear need. No microservices.
- Use application events only where async decoupling really helps (for example webhooks, notifications).
- transaction owns transaction_participants, a read model of who took part in each transaction. History and statements read it, and get counterparties through UserService. Read-only queries with optional filters may use an EntityManager repository (TransactionHistoryRepository).

## Errors

- Each module defines its own exceptions in `<module>/exception`, extending `common.exception.ApiException(status, code, message)`.
- `GlobalExceptionHandler` (one `@RestControllerAdvice`) turns them into the `ApiError` body. Controllers and services never build error responses by hand.
- Errors rejected by Spring Security's filter chain (401, 403) are written by `RestSecurityErrorHandler`, because they never reach controllers.

## Security

`SecurityConfig` in `common/config`: stateless (no sessions), CSRF off, BCrypt `PasswordEncoder`. Public: `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout`, health check, API docs (dev). Everything else needs authentication.

JWT is verified by the OAuth2 resource server; `JwtPrincipalConverter` builds the principal. The bearer token is ignored on the public auth paths.

## Layers

- Controller: HTTP, request validation, delegates to service. No business logic.
- Service: business rules and `@Transactional` boundaries.
- Repository: Spring Data JPA only.
- Entity: persistence model, never returned from the API.
- DTO and Mapper (MapStruct): API contracts, no business logic.

## Transfer flow

One `@Transactional` service method in `transaction`: check idempotency key, lock both wallets in id order, check balance and limits, write debit and credit ledger entries, update cached balances, mark the transaction `COMPLETED`.