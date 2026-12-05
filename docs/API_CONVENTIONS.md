# Orthonik — API Conventions

REST over JSON. Base path `/api/v1`. Breaking changes go to `/api/v2`.

## 1. URLs and Methods

- Plural nouns in kebab-case: `/wallets`, `/transactions`. No verbs in URLs except for actions that are not resources (e.g., `/auth/login`).
- `GET` — Read.
- `POST` — Create or perform an action.
- `PATCH` — Partial update.
- `DELETE` — Remove.
- IDs in URLs are UUIDs. Never expose internal BIGINT IDs (ledger entries, idempotency keys).

### MVP Endpoints

**Authentication and Wallets — BUILT**
```text
POST /auth/register
POST /auth/login
POST /auth/refresh
POST /auth/logout

POST /wallets
GET  /wallets
GET  /wallets/{id}
```

**Transactions — BUILT**
```text
POST /top-ups
POST /withdrawals
POST /transfers
GET  /transactions
GET  /transactions/{id}
```

**Limits — PLANNED**
```text
GET /limits
```

## 2. HTTP Status Codes

| Status | Meaning | Usage |
|---|---|---|
| 200 | OK | Successful request |
| 201 | Created | Resource created (with `Location` header) |
| 204 | No Content | Successful request without response body |
| 400 | Bad Request | Invalid request or missing header |
| 401 | Unauthorized | Not authenticated |
| 403 | Forbidden | Authenticated but not allowed |
| 404 | Not Found | Resource not found or belongs to another user |
| 409 | Conflict | Idempotency, duplicate resource, or version conflict |
| 422 | Unprocessable Entity | Business rule violation |
| 500 | Internal Server Error | Unexpected server error |

A `404` is also returned when a resource belongs to another user, preventing resource existence from being leaked.

## 3. Request and Response Conventions

- Use DTOs only, named `XxxRequest` and `XxxResponse`.
- Never return database entities directly.
- Inputs passed between modules must use internal `XxxCommand` records, not HTTP DTOs.
  - Example: Identity hashes the password and sends a `CreateUserCommand` to the User module.
- Successful responses return the DTO directly, without an additional wrapper.
- Validate request DTOs using Bean Validation and `@Valid` in controllers.
- Money amounts must be represented as JSON strings (e.g., `"100.0000"`) to avoid floating-point precision loss.
- Every monetary amount must include an ISO 4217 `currency` code.
- Timestamps must use ISO-8601 in UTC.
- JSON field names must use `camelCase`.

## 4. Error Handling

All API errors must follow one consistent response structure using `ApiError` in `common/response`.

### Standard Error Response

```json
{
  "timestamp": "2026-12-02T10:15:30Z",
  "status": 422,
  "code": "INSUFFICIENT_FUNDS",
  "message": "Wallet balance is too low",
  "path": "/api/v1/transfers",
  "details": [
    {
      "field": "amount",
      "message": "must be greater than 0"
    }
  ]
}
```

Rules:

- `code` is a stable uppercase string that clients can rely on.
- `details` is included only for validation errors.
- Unexpected exceptions must never expose internal implementation details.

### Error Codes

#### 400 — Bad Request

| Code | Description |
|---|---|
| `VALIDATION_FAILED` | Request validation failed |
| `MALFORMED_REQUEST` | Invalid request body or format |
| `INVALID_IDEMPOTENCY_KEY` | Invalid idempotency key |
 
#### 401 — Unauthorized

| Code | Description |
|---|---|
| `UNAUTHORIZED` | Authentication required or invalid authentication |

#### 403 — Forbidden

| Code | Description |
|---|---|
| `FORBIDDEN` | User does not have permission |
| `USER_NOT_ACTIVE` | User account is inactive |

#### 404 — Not Found

| Code | Description |
|---|---|
| `USER_NOT_FOUND` | User does not exist |
| `WALLET_NOT_FOUND` | Wallet does not exist |

#### 409 — Conflict

| Code | Description |
|---|---|
| `EMAIL_ALREADY_EXISTS` | Email is already registered |
| `WALLET_ALREADY_EXISTS` | Wallet with the same currency already exists |
| `IDEMPOTENCY_KEY_REUSED` | Idempotency key reused with a different request body |
| `REQUEST_IN_PROGRESS` | A request with the same idempotency key is still processing |
| `RESOURCE_BUSY` | Resource is currently being processed or locked |

#### 422 — Unprocessable Entity

| Code | Description |
|---|---|
| `INSUFFICIENT_FUNDS` | Wallet balance is insufficient |
| `WALLET_NOT_ACTIVE` | Wallet is inactive |
| `RECIPIENT_NOT_ACTIVE` | Transfer recipient is inactive |
| `SAME_WALLET_TRANSFER` | Source and destination wallets are identical |
| `CURRENCY_MISMATCH` | Source and destination currencies do not match |
| `PER_TRANSACTION_LIMIT_EXCEEDED` | Transaction exceeds the permitted per-transaction limit |
| `DAILY_LIMIT_EXCEEDED` | Daily transaction limit exceeded |

#### 500 — Internal Server Error

| Code | Description |
|---|---|
| `INTERNAL_ERROR` | Unexpected server error |

### How Errors Are Produced

- Business errors must throw module-specific exceptions extending `ApiException`, containing an HTTP status and error code.
- Example: `EmailAlreadyExistsException` returns `409 EMAIL_ALREADY_EXISTS`.
- `GlobalExceptionHandler` converts exceptions into the standard `ApiError` response.
- No `try/catch` blocks in controllers.
- Spring's own errors (unknown URL, wrong method, missing header) retain their appropriate HTTP status and use the status name as the error code (e.g., `NOT_FOUND`, `METHOD_NOT_ALLOWED`).
- Unexpected exceptions return a generic `INTERNAL_ERROR` message. The actual exception is only logged.
- Spring Security's filter-chain errors (`401` and `403`) are handled by `RestSecurityErrorHandler` using the same response structure.
- Unknown enum values in request bodies (e.g., currency `EUR`) return `400 MALFORMED_REQUEST`.

## 5. Wallets

### Create Wallet

`POST /wallets`

Request:
```json
{
  "currency": "BDT"
}
```

Response:
- `201 Created`
- Include a `Location` header.
- Duplicate currency returns `409 WALLET_ALREADY_EXISTS`.

### Get All Wallets

`GET /wallets`

- Returns the authenticated user's own wallets.
- Paginated.
- Supports sorting by `createdAt` or `currency`.

### Get Wallet by ID

`GET /wallets/{id}`

- Returns `404 WALLET_NOT_FOUND` if the wallet does not exist or belongs to another user.

### Wallet Response

```json
{
  "id": "uuid",
  "currency": "BDT",
  "balance": "1000.0000",
  "status": "ACTIVE",
  "createdAt": "2026-12-02T10:15:30Z",
  "updatedAt": "2026-12-02T10:15:30Z"
}
```

## 6. Pagination

All list endpoints must support pagination.

### Query Parameters

| Parameter | Description | Default |
|---|---|---|
| `page` | Page number (starting from 0) | `0` |
| `size` | Number of records per page (maximum 100) | `20` |
| `sort` | Sorting criteria | Newest first |

### Pagination Response

```json
{
  "content": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0
}
```

## 7. Authentication and Authorization

### Public Endpoints

The following endpoints do not require an access token:

```text
POST /auth/register
POST /auth/login
POST /auth/refresh
POST /auth/logout

GET /actuator/health
```

- Refresh and logout use the refresh token cookie.
- API documentation is publicly accessible in development environments only.

### Protected Endpoints

Every other endpoint requires:

```http
Authorization: Bearer <access-token>
```

### User Status

Inactive users must not be allowed to perform protected operations.

Return:

```text
403 USER_NOT_ACTIVE
```

## 8. Idempotency

Financial operations must be idempotent to prevent duplicate transactions caused by retries or network failures.

The following endpoints require an `Idempotency-Key` header:

```text
POST /top-ups
POST /withdrawals
POST /transfers
```

### Rules

1. Missing idempotency key returns `400`.
2. Invalid idempotency key returns `400 INVALID_IDEMPOTENCY_KEY`.
3. Same key with the same request body returns the previously stored response.
4. Same key with a different request body returns `409 IDEMPOTENCY_KEY_REUSED`.
5. If the original request is still processing, return `409 REQUEST_IN_PROGRESS`.
6. If the required resource is locked or unavailable for processing, return `409 RESOURCE_BUSY`.

The idempotency mechanism must prevent duplicate financial operations even when clients retry requests.

Internal idempotency identifiers must never be exposed to API consumers.