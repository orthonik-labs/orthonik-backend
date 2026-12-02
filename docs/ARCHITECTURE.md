# Orthonik — Architecture

Modular monolith: one Spring Boot app, split into business modules by domain.

## Packages

```text
com.orthonik.backend
├── common/          shared config, exceptions, error and page responses, small utils
├── modules/
│   ├── identity/    auth, JWT, refresh tokens
│   ├── user/        user profile
│   ├── wallet/      wallets and balances
│   ├── transaction/ top-up, withdraw, transfer, idempotency
│   ├── ledger/      append-only ledger entries
│   └── notification/ (later)
└── infrastructure/  security config, persistence config, external integrations
```

Inside a module, create only what is needed: `controller`, `service`, `repository`, `entity`, `dto`, `mapper`.

## Rules

- A module owns its entities and repositories. Other modules call its service, never its repository or entities.
- No circular dependencies.
- `common` stays small. No business logic there.
- Do not add modules, layers, or abstractions without a clear need. No microservices.
- Use application events only where async decoupling really helps (for example webhooks, notifications).

## Layers

- Controller: HTTP, request validation, delegates to service. No business logic.
- Service: business rules and `@Transactional` boundaries.
- Repository: Spring Data JPA only.
- Entity: persistence model, never returned from the API.
- DTO and Mapper (MapStruct): API contracts, no business logic.

## Transfer flow

One `@Transactional` service method in `transaction`: check idempotency key, lock both wallets in id order, check balance and limits, write debit and credit ledger entries, update cached balances, mark the transaction `COMPLETED`.