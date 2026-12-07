# Orthonik — API Conventions

REST over JSON. Base path `/api/v1`. Breaking changes go to `/api/v2`.

## 1. URLs and Methods

- Plural nouns in kebab-case: `/wallets`, `/transactions`. No verbs in URLs except for actions that are not resources (e.g., `/auth/login`).
- `GET` — Read.
- `POST` — Create or perform an action.
- `PATCH` — Partial update.
- `DELETE` — Remove.
- IDs in URLs are UUIDs. Never expose internal BIGINT IDs (ledger entries, idempotency keys, participant rows).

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

**Money movement — BUILT**
```text
POST /top-ups
POST /withdrawals
POST /transfers
```

**History, statements and limits — BUILT**
```text
GET /transactions
GET /statements
GET /limits
```

**Planned**
```text
GET /transactions/{id}
```

The money-movement endpoints return a `Location` header that points to `/api/v1/transactions/{id}`. That endpoint is not built yet, so the header leads to a 404 until it is.

## 2. HTTP Status Codes

| Status | Meaning | Usage |
|---|---|---|
| 200 | OK | Successful request |
| 201 | Created | Resource created (with `Location` header) |
| 204 | No Content | Successful request without response body |
| 400 | Bad Request | Invalid request or missing header or parameter |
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
- Date filters (`from`, `to`) are plain dates (`2026-12-01`) interpreted as Asia/Dhaka days, both inclusive. The server converts them to UTC instants. This is the same business zone as the daily limits.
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
| `VALIDATION_FAILED` | Request validation failed (also: date range, currency or format rules) |
| `MALFORMED_REQUEST` | Invalid request body, or a query or path parameter that cannot be converted (bad date, unknown enum value, bad UUID) |
| `INVALID_IDEMPOTENCY_KEY` | Invalid idempotency key |
| `BAD_REQUEST` | A required query parameter or header is missing (Spring status name) |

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
| `WALLET_NOT_FOUND` | Wallet does not exist, belongs to another user, or is a system wallet |

#### 409 — Conflict

| Code | Description |
|---|---|
| `EMAIL_ALREADY_EXISTS` | Email is already registered |
| `WALLET_ALREADY_EXISTS` | Wallet with the same currency already exists |
| `IDEMPOTENCY_KEY_REUSED` | Idempotency key reused with a different request body |
| `REQUEST_IN_PROGRESS` | A request with the same idempotency key is still processing |
| `RESOURCE_BUSY` | Resource is currently being processed or locked (lock timeout or deadlock; the client can retry) |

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
| `STATEMENT_TOO_LARGE` | A PDF statement would have more than 5,000 rows |

#### 500 — Internal Server Error

| Code | Description |
|---|---|
| `INTERNAL_ERROR` | Unexpected server error |

### How Errors Are Produced

- Business errors must throw module-specific exceptions extending `ApiException`, containing an HTTP status and error code.
- Example: `EmailAlreadyExistsException` returns `409 EMAIL_ALREADY_EXISTS`.
- `GlobalExceptionHandler` converts exceptions into the standard `ApiError` response.
- No `try/catch` blocks in controllers.
- Spring's own errors (unknown URL, wrong method, missing header or parameter) retain their appropriate HTTP status and use the status name as the error code (e.g., `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `BAD_REQUEST`).
- Unexpected exceptions return a generic `INTERNAL_ERROR` message. The actual exception is only logged.
- Spring Security's filter-chain errors (`401` and `403`) are handled by `RestSecurityErrorHandler` using the same response structure.
- Unknown enum values in request bodies (e.g., currency `EUR`) and parameters that cannot be converted (e.g., `type=NOPE`, `from=not-a-date`) return `400 MALFORMED_REQUEST`.
- A statement is written straight to the response stream. All validation happens before the first byte, so errors still come back as JSON. A failure while writing cannot change the status and is only logged.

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

`GET /transactions` ignores `sort` and always returns newest first.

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

Inactive users must not be allowed to perform protected operations that move money.

Return:

```text
403 USER_NOT_ACTIVE
```

Reading history and statements is allowed for frozen and closed users.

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
7. A rejected request saves nothing, so the same key can be used again.

The idempotency mechanism must prevent duplicate financial operations even when clients retry requests.

Internal idempotency identifiers must never be exposed to API consumers.

## 9. Money Movement

Each request needs `Authorization` and `Idempotency-Key`. All amounts are strings. The user id always comes from the token.

### Top-up and Withdrawal

`POST /top-ups` and `POST /withdrawals`

```json
{
  "walletId": "uuid",
  "amount": "100"
}
```

### Transfer

`POST /transfers`

```json
{
  "sourceWalletId": "uuid",
  "destinationWalletId": "uuid",
  "amount": "30"
}
```

### Responses

- `201 Created` with a `Location` header. The body has `type`, `status` (`COMPLETED`) and `amount` (4 decimals). Other fields: TO CONFIRM.
- A zero amount returns `400 VALIDATION_FAILED`.
- The user's own wallet must be used as the source. Another user's wallet returns `404 WALLET_NOT_FOUND`. A system wallet as the destination of a transfer also returns `404 WALLET_NOT_FOUND`.
- A frozen or closed user returns `403 USER_NOT_ACTIVE`. A frozen or closed recipient returns `422 RECIPIENT_NOT_ACTIVE`, and nothing is moved.
- Other business errors: `422 INSUFFICIENT_FUNDS`, `422 CURRENCY_MISMATCH`, `422 PER_TRANSACTION_LIMIT_EXCEEDED`, `422 DAILY_LIMIT_EXCEEDED`.

Each successful movement also records the participant rows used by history and statements.

## 10. Limits

`GET /limits`

- Returns the user's per-transaction and daily limits, per currency and type.
- The response has a `limits` array. Each item includes `currency`, `type`, `usedToday` and `remainingToday`. Other fields: TO CONFIRM.
- Limits reset at midnight Asia/Dhaka.

## 11. Transaction History

`GET /transactions`

- Returns the authenticated user's own transactions, newest first, paginated.
- A user sees a transaction when they are a participant: the sender and the recipient both see a transfer.
- Only your own rows are ever returned.

### Query Parameters

| Parameter | Description |
|---|---|
| `from` | First day, plain date, Asia/Dhaka, inclusive (optional) |
| `to` | Last day, plain date, Asia/Dhaka, inclusive (optional) |
| `type` | `TOPUP`, `WITHDRAWAL`, `TRANSFER` (optional, exact uppercase) |
| `status` | `PENDING`, `COMPLETED`, `FAILED`, `REVERSED` (optional, exact uppercase) |
| `currency` | 3-letter code, case-insensitive (optional) |
| `page`, `size` | Paging, as in section 6 |

Errors: `from` after `to` returns `400 VALIDATION_FAILED`. A bad date or an unknown `type` or `status` returns `400 MALFORMED_REQUEST`. A currency that is not 3 letters returns `400 VALIDATION_FAILED`.

### History Item

```json
{
  "id": "uuid",
  "type": "TRANSFER",
  "status": "COMPLETED",
  "amount": "500.0000",
  "currency": "BDT",
  "reference": "TXN-0123456789abcdef",
  "description": "Wallet transfer",
  "direction": "CREDIT",
  "counterparty": {
    "fullName": "Bob Karim",
    "email": "bob@example.com"
  },
  "createdAt": "2026-12-02T10:15:30Z"
}
```

- `direction` is from the user's side: `DEBIT` for money out, `CREDIT` for money in.
- `counterparty` is the other user and shows their full name and full email, so a recipient knows who sent the money. It is `null` for top-ups and withdrawals, because the other side is the system.

## 12. Statements

`GET /statements`

Downloads the user's statement for one currency, oldest first, with the running balance.

### Query Parameters (all required)

| Parameter | Description |
|---|---|
| `from` | First day, plain date, Asia/Dhaka, inclusive |
| `to` | Last day, plain date, Asia/Dhaka, inclusive |
| `currency` | 3-letter code, case-insensitive |
| `format` | `csv` or `pdf`, case-insensitive |

### Rules

- A statement includes every transaction of that currency in the period. There are no type or status filters, so the running balance has no gaps.
- The period must not be longer than 366 days. Otherwise: `400 VALIDATION_FAILED`.
- A statement never includes anything after the moment of the request.
- A currency the user has no wallet in returns an empty statement with zero balances.
- Response headers: `Content-Type` (`text/csv; charset=UTF-8` or `application/pdf`), `Content-Disposition: attachment; filename="statement-BDT-2026-12-01_2026-12-07.csv"`, and `Cache-Control: no-store`.

### CSV

- UTF-8 with a byte order mark, so Excel shows non-Latin names correctly. Rows end with CRLF.
- Columns: `date`, `reference`, `type`, `description`, `counterpartyName`, `counterpartyEmail`, `direction`, `amount`, `currency`, `balanceAfter`.
- `date` is ISO-8601 UTC. Amounts and balances are plain strings with 4 decimals.
- A text cell that starts with `=`, `+`, `-`, `@`, tab or CR gets a leading `'`, so spreadsheets do not run it as a formula. Cells with commas, quotes or line breaks are quoted.
- Read in batches of 1,000, so there is no row limit.

### PDF

- Header: account holder, currency, period, opening balance and closing balance. Then a table with Date (UTC), Reference, Type, Details, Debit, Credit and Balance.
- At most 5,000 rows. More returns `422 STATEMENT_TOO_LARGE`, and the user should use a shorter period or CSV.
- The built-in Helvetica font cannot draw characters outside Latin-1. They are printed as `?`.