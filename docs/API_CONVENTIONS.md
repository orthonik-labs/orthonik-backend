# Orthonik — API Conventions

REST over JSON. Base path `/api/v1`. Breaking changes go to `/api/v2`.

## URLs and methods

- Plural nouns in kebab-case: `/wallets`, `/transactions`. No verbs in URLs except for actions that are not resources (`/auth/login`).
- `GET` read, `POST` create or action, `PATCH` partial update, `DELETE` remove.
- Ids in URLs are UUIDs. Never expose internal BIGINT ids (ledger entries, idempotency keys).

MVP endpoints (auth and wallets are built; the rest are planned):

```text
POST /auth/register   POST /auth/login   POST /auth/refresh   POST /auth/logout
POST /wallets         GET  /wallets      GET  /wallets/{id}
POST /top-ups         POST /withdrawals  POST /transfers
GET  /transactions    GET  /transactions/{id}
```

## Status codes

`200` OK, `201` created (with `Location` header), `204` no content, `400` invalid request or missing header, `401` not authenticated, `403` not allowed, `404` not found (also used for another user's resource, so existence is not leaked), `409` conflict (idempotency or version conflict), `422` business rule failed (for example insufficient funds), `500` unexpected (no details leaked).

## Request and response

- DTOs only, named `XxxRequest` and `XxxResponse`. Never return entities. Inputs passed between modules are internal `XxxCommand` records, not HTTP DTOs (for example identity hashes the password, then sends `CreateUserCommand` to user).
- Success returns the DTO directly, no wrapper.
- Validate request DTOs with Bean Validation and `@Valid` in the controller.
- Money amounts are JSON strings (`"100.0000"`) to avoid float loss, with an ISO 4217 `currency` code.
- Timestamps are ISO-8601 in UTC. Field names are `camelCase`.

## Errors

One shape for every error (`ApiError` in `common/response`):

```json
{
  "timestamp": "2026-12-02T10:15:30Z",
  "status": 422,
  "code": "INSUFFICIENT_FUNDS",
  "message": "Wallet balance is too low",
  "path": "/api/v1/transfers",
  "details": [{ "field": "amount", "message": "must be greater than 0" }]
}
```

`code` is a stable uppercase string clients can rely on. `details` is only present for validation errors.

How errors are produced:

- Business errors: throw a module exception that extends `ApiException` with a status and code (for example `EmailAlreadyExistsException`: 409 `EMAIL_ALREADY_EXISTS`). `GlobalExceptionHandler` converts it. No `try/catch` in controllers.
- Existing codes: `VALIDATION_FAILED` (400), `MALFORMED_REQUEST` (400), `UNAUTHORIZED` (401), `FORBIDDEN` (403), `USER_NOT_FOUND` (404), `WALLET_NOT_FOUND` (404), `EMAIL_ALREADY_EXISTS` (409), `WALLET_ALREADY_EXISTS` (409), `INTERNAL_ERROR` (500). Spring's own errors (unknown URL, wrong method, missing header) keep their status and use the status name as code (`NOT_FOUND`, `METHOD_NOT_ALLOWED`).
- Unexpected exceptions return a generic `INTERNAL_ERROR` message. The real error is only logged.
- 401 and 403 produced by Spring Security's filter chain are written by `RestSecurityErrorHandler` in the same shape.

An unknown enum value in a request body (for example currency `EUR`) is 400 `MALFORMED_REQUEST`.

## Wallets

- `POST /wallets` with `{ "currency": "BDT" }`: 201 with `Location`. Duplicate currency: 409.
- `GET /wallets`: own wallets, paginated; sort by `createdAt` or `currency`.
- `GET /wallets/{id}`: 404 if missing or owned by someone else.
- Response: `id`, `currency`, `balance` (string), `status`, `createdAt`, `updatedAt`.

## Pagination

List endpoints take `page` (from 0), `size` (default 20, max 100), and `sort` (default newest first). Response:

```json
{ "content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0 }
```

## Auth and idempotency

- Public (no token): `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout` (refresh and logout use the refresh token cookie), `/actuator/health`, and API docs in dev. Every other endpoint needs `Authorization: Bearer <access token>`.
- `POST /top-ups`, `/withdrawals`, `/transfers` require an `Idempotency-Key` header. Missing: `400`. Same key and same body: return the stored response. Same key with a different body: `409`.