# API Contracts — AI-Powered Expense Tracker

> **Status:** PROPOSED — No endpoints implemented yet. All public paths are accessed through the API Gateway at `:8080`. Internal endpoints (`/internal/**`) are never exposed via the Gateway.

---

## 1. General Conventions

| Aspect | Convention |
|---|---|
| Base URL | `http://localhost:8080` (via Gateway) |
| Content-Type | `application/json` |
| Authentication | Bearer JWT token in `Authorization` header (issued by User Service via `NimbusJwtEncoder`) |
| Date format | `YYYY-MM-DD` (ISO 8601) |
| Timestamp format | `YYYY-MM-DDTHH:mm:ss` (ISO 8601, UTC) |
| Month format | `YYYY-MM` |
| Currency | INR (implicit, max 2 decimal places) |
| ID format | UUID string (`CHAR(36)`) |
| Error format | Consistent error response body (see §9) |

---

## 2. User Service Endpoints

### 2.1 POST /api/auth/register

**Auth:** Public

**Request:**
```json
{
  "fullName": "Rishabh Tiwari",
  "email": "rishabh@example.com",
  "password": "SecureP@ss123"
}
```

**Validation:**
- `fullName`: Required, 2–100 chars
- `email`: Required, valid email format, unique
- `password`: Required, min 8 chars

**Response (201 Created):**
```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "fullName": "Rishabh Tiwari",
  "email": "rishabh@example.com",
  "createdAt": "2026-11-28T09:00:00"
}
```

**Errors:** `400` Validation failure | `409` Email already registered

---

### 2.2 POST /api/auth/login

**Auth:** Public

**Request:**
```json
{
  "email": "rishabh@example.com",
  "password": "SecureP@ss123"
}
```

**Response (200 OK):**
```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

**Errors:** `401` Invalid credentials

---

### 2.3 GET /api/users/me

**Auth:** Bearer JWT

**Response (200 OK):**
```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "fullName": "Rishabh Tiwari",
  "email": "rishabh@example.com",
  "createdAt": "2026-11-28T09:00:00",
  "updatedAt": "2026-11-28T09:00:00"
}
```

**Errors:** `401` Missing or invalid token

---

### 2.4 PUT /api/users/me

**Auth:** Bearer JWT

**Request:**
```json
{
  "fullName": "Rishabh T."
}
```

**Response (200 OK):** Updated user profile.

---

### 2.5 GET /api/users/{id}

**Auth:** Bearer JWT

**Purpose:** Limited public user lookup (for splitting service member validation/display).

**Response (200 OK):**
```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "fullName": "Rishabh Tiwari"
}
```

> **Note (Phase 1C Privacy Refinement):** Excludes `email`, `passwordHash`, `createdAt`, and `updatedAt` to avoid exposing private account details in arbitrary authenticated user lookups. Email remains available on `GET /api/users/me`.

**Errors:** `404` User not found

---

## 3. Expense Service Endpoints

### 3.1 POST /api/expenses

**Auth:** Bearer JWT (`userId` extracted from validated JWT `sub`)

**Request:**
```json
{
  "title": "Lunch at restaurant",
  "amount": 450.00,
  "category": "FOOD",
  "description": "Team lunch at office canteen",
  "expenseDate": "2026-11-28"
}
```

**Validation:**
- `title`: Required, 1–200 chars
- `amount`: Required, `> 0`, max 2 decimal places (`@Digits(integer = 10, fraction = 2)`)
- `category`: Required, valid enum value (`FOOD`, `TRANSPORT`, `SHOPPING`, `BILLS`, `ENTERTAINMENT`, `HEALTH`, `EDUCATION`, `TRAVEL`, `OTHER`)
- `expenseDate`: Required, valid date
- `description`: Optional, max 500 chars

**Response (201 Created):**
```json
{
  "id": "660e8400-e29b-41d4-a716-446655440001",
  "userId": "550e8400-e29b-41d4-a716-446655440000",
  "title": "Lunch at restaurant",
  "amount": 450.00,
  "category": "FOOD",
  "description": "Team lunch at office canteen",
  "expenseDate": "2026-11-28",
  "createdAt": "2026-11-28T09:15:00",
  "updatedAt": "2026-11-28T09:15:00"
}
```

**Post-commit behavior:** After the DB transaction commits, Expense Service calculates the committed total for `(userId, category, month)` and calls `POST /internal/alerts/evaluate` synchronously with bounded timeouts. Failures are logged and do not fail the `201 Created` response.

**Errors:** `400` Validation failure

---

### 3.2 GET /api/expenses

**Auth:** Bearer JWT

**Query params (optional):** `page` (default `0`), `size` (default `20`)

**Response (200 OK):** Paginated list of the authenticated user's expenses.

---

### 3.3 GET /api/expenses/{id}

**Auth:** Bearer JWT

**Response (200 OK):** Single expense object.

**Errors:** `403` Expense belongs to another user | `404` Expense not found

---

### 3.4 PUT /api/expenses/{id}

**Auth:** Bearer JWT (must own the expense)

**Request:** Same shape as POST.

**Response (200 OK):** Updated expense object.

**Post-commit behavior:** Evaluates all affected `(category, month)` scopes (both old and new if category or month changed) via `POST /internal/alerts/evaluate`.

**Errors:** `400` Validation failure | `403` Not the owner | `404` Not found

---

### 3.5 DELETE /api/expenses/{id}

**Auth:** Bearer JWT (must own the expense)

**Response:** `204 No Content`

**Post-commit behavior:** Re-evaluates the affected `(category, month)` scope via `POST /internal/alerts/evaluate`.

**Errors:** `403` Not the owner | `404` Not found

---

### 3.6 GET /api/expenses/category/{category}

**Auth:** Bearer JWT

**Response (200 OK):** List of expenses in that category for the authenticated user.

---

### 3.7 GET /api/expenses/monthly

**Auth:** Bearer JWT

**Query params:** `month` (required, format: `YYYY-MM`)

**Response (200 OK):** List of expenses for the specified month.

---

### 3.8 GET /api/expenses/internal-summary (User-Authorized Read for Analytics)

Wait — Analytics Service needs to read the authenticated user's expenses using their forwarded Bearer JWT (`Authorization: Bearer <token>`).
- **Endpoint:** `GET /internal/expenses/user` (no `{userId}` path param needed — user identity comes strictly from the validated JWT `sub`!)
- Let's define all internal endpoints cleanly in **Section 7 (Internal Service APIs)**.

---

## 4. Analytics Service Endpoints

### 4.1 GET /api/analytics/summary

**Auth:** Bearer JWT

**Query params:** `month` (optional, `YYYY-MM`, defaults to current month)

**Response (200 OK):**
```json
{
  "month": "2026-11",
  "totalExpenses": 15000.00,
  "transactionCount": 23,
  "averageDailySpending": 500.00,
  "topCategory": "FOOD",
  "topCategoryAmount": 5000.00
}
```

> **Average Daily Spending Definition:** `totalExpenses / daysInMonth` (or days elapsed if current month; documented consistently in service implementation).

---

### 4.2 GET /api/analytics/monthly

**Auth:** Bearer JWT

**Query params:** `months` (optional, default `6`, max `12`)

**Response (200 OK):** Monthly spending totals and counts.

---

### 4.3 GET /api/analytics/categories

**Auth:** Bearer JWT

**Query params:** `month` (optional, `YYYY-MM`)

**Response (200 OK):** Category breakdown with totals, percentages, and counts.

---

### 4.4 GET /api/analytics/top-categories

**Auth:** Bearer JWT

**Query params:** `month` (optional), `limit` (optional, default `5`)

**Response (200 OK):** Top spending categories sorted descending.

---

### 4.5 POST /api/analytics/insights

**Auth:** Bearer JWT

**Purpose:** Generate and persist new AI insights for the specified month using the Gemini REST API (`gemini-3.8-flash` default).

**Request:**
```json
{
  "month": "2026-11"
}
```

**Response (201 Created):**
```json
{
  "id": "770e8400-e29b-41d4-a716-446655440002",
  "month": "2026-11",
  "insightText": "Your food spending accounts for 33% of your November spending...",
  "generatedAt": "2026-11-28T10:00:00"
}
```

**Errors:** `503` Gemini API unavailable, quota exhausted, or invalid AI response (normal analytics endpoints remain operational).

---

### 4.6 GET /api/analytics/insights

**Auth:** Bearer JWT

**Query params:** `month` (optional, `YYYY-MM`)

**Response (200 OK):** List of previously persisted insights for the user.

---

## 5. Splitting Service Endpoints

### 5.1 POST /api/groups

**Auth:** Bearer JWT

**Request:** `{ "name": "Flatmates November" }`

**Response (201 Created):** Group details with creator automatically added as first member.

---

### 5.2 GET /api/groups

**Auth:** Bearer JWT

**Response (200 OK):** List of groups the authenticated user belongs to.

---

### 5.3 GET /api/groups/{id}

**Auth:** Bearer JWT (must be a group member)

**Response (200 OK):** Group details with member list.

**Errors:** `403` Not a group member | `404` Group not found

---

### 5.4 POST /api/groups/{id}/members

**Auth:** Bearer JWT (must be the group creator)

**Request:** `{ "userId": "550e8400-e29b-41d4-a716-446655440099" }`

**Validation:** User must exist (validated via `GET /api/users/{id}` with forwarded Bearer JWT) and not already be a member.

**Response (200 OK):** Updated group with member list.

**Errors:** `400` Already a member | `403` Not the group creator | `404` User or group not found

---

### 5.5 POST /api/groups/{id}/expenses

**Auth:** Bearer JWT (must be a group member)

**Request:**
```json
{
  "title": "Dinner at Pizza Hut",
  "totalAmount": 1000.00,
  "paidBy": "550e8400-e29b-41d4-a716-446655440000",
  "participantIds": [
    "550e8400-e29b-41d4-a716-446655440000",
    "550e8400-e29b-41d4-a716-446655440099",
    "550e8400-e29b-41d4-a716-446655440088"
  ],
  "expenseDate": "2026-11-28"
}
```

**Exact Integer-Paise Equal Split Calculation:**
- `totalAmount` validated to `<= 2` decimal places (`1000.00` → `100000` paise).
- `100000 / 3 = 33333` paise remainder `1` paisa.
- First `1` participant receives `33334` paise (`333.34`), remaining `2` participants receive `33333` paise (`333.33`).
- Sum: `333.34 + 333.33 + 333.33 = 1000.00` exact.

**Response (201 Created):** Shared expense with splits.

---

### 5.6 GET /api/groups/{id}/expenses

**Auth:** Bearer JWT (must be a group member)

**Response (200 OK):** List of shared expenses in the group.

---

### 5.7 GET /api/groups/{id}/balances

**Auth:** Bearer JWT (must be a group member)

**Response (200 OK):** Net balances per member (`totalPaid - totalOwed`; sum of all balances = `0.00`).

---

### 5.8 GET /api/groups/{id}/settlements

**Auth:** Bearer JWT (must be a group member)

**Response (200 OK):** Simplified settlement suggestions (not recorded payments).

---

## 6. Alert Service Endpoints

### 6.1 POST /api/budgets

**Auth:** Bearer JWT

**Request:** `{ "category": "FOOD", "monthlyLimit": 5000.00, "month": "2026-11" }`

**Response (201 Created):** Created budget. Triggers independent spending lookup (`GET /internal/expenses/category-total`) and threshold evaluation.

**Errors:** `409` Budget already exists for `(user, category, month)`

---

### 6.2 GET /api/budgets

**Auth:** Bearer JWT

**Query params:** `month` (optional, `YYYY-MM`)

**Response (200 OK):** List of budgets. May perform on-demand reconciliation against Expense Service if stale.

---

### 6.3 PUT /api/budgets/{id}

**Auth:** Bearer JWT (must own the budget)

**Request:** `{ "monthlyLimit": 6000.00 }`

**Response (200 OK):** Updated budget. Re-evaluates thresholds against Expense Service.

---

### 6.4 DELETE /api/budgets/{id}

**Auth:** Bearer JWT (must own the budget)

**Response:** `204 No Content`

---

### 6.5 GET /api/alerts

**Auth:** Bearer JWT

**Query params:** `unreadOnly` (optional, boolean, default `false`)

**Response (200 OK):** List of alerts for the user.

---

### 6.6 PATCH /api/alerts/{id}/read

**Auth:** Bearer JWT (must own the alert)

**Response (200 OK):** Updated alert with `isRead: true`.

---

## 7. Internal Service Endpoints (NOT Exposed via Gateway)

All `/internal/**` endpoints live outside public Gateway route namespaces and are **never** routed by the API Gateway.

### 7.1 GET /internal/expenses/category-total (Expense Service)

**Caller:** Alert Service (during budget creation, update, or reconciliation)

**Authentication & Authorization Contract:**
1. **User Identity:** Requires valid `Authorization: Bearer <user-jwt>` forwarded from the authenticated user's request. Expense Service extracts `userId` from the validated JWT `sub` claim (never from arbitrary client headers).
2. **Service Credential:** Requires `X-Service-Token: <INTERNAL_SERVICE_SECRET>` header validated in constant time.
3. **Query params:** `category` (required, valid enum), `month` (required, `YYYY-MM`). (Optional `userId` query param, if present, must match JWT `sub` or return `403 Forbidden`).

**Response (200 OK):**
```json
{
  "userId": "550e8400-e29b-41d4-a716-446655440000",
  "category": "FOOD",
  "month": "2026-11",
  "totalSpent": 2500.00,
  "evaluatedAt": "2026-11-28T10:05:00"
}
```

---

### 7.2 GET /internal/expenses/user (Expense Service)

**Caller:** Analytics Service (during analytics or insight generation requests)

**Authentication & Authorization Contract:**
1. **User Identity:** Requires valid `Authorization: Bearer <user-jwt>` forwarded from the user's request. Expense Service extracts `userId` strictly from the validated JWT `sub` claim.
2. **Service Credential:** Requires `X-Service-Token: <INTERNAL_SERVICE_SECRET>` header.
3. **Query params (optional):** `month` (`YYYY-MM`).

**Response (200 OK):** List of expenses owned by the authenticated user.

---

### 7.3 POST /internal/alerts/evaluate (Alert Service)

**Caller:** Expense Service (after an expense CUD transaction commits)

**Authentication & Authorization Contract:**
1. **Service Credential:** Requires `X-Service-Token: <INTERNAL_SERVICE_SECRET>` header validated in constant time by Alert Service's internal security filter.
2. **Validation:** Validates all request fields (`userId` valid UUID, `category` valid enum, `month` `YYYY-MM`, `committedTotal >= 0`, `evaluatedAt` non-null).

**Request:**
```json
{
  "userId": "550e8400-e29b-41d4-a716-446655440000",
  "category": "FOOD",
  "month": "2026-11",
  "committedTotal": 4200.00,
  "evaluatedAt": "2026-11-28T10:15:00"
}
```

**Behavior:**
1. Find matching budget for `(userId, category, month)`. If none, return `204 No Content`.
2. If `budget.lastEvaluatedAt != null && evaluatedAt.isBefore(budget.lastEvaluatedAt)`, ignore stale request and return `200 OK`.
3. Update `budget.lastEvaluatedAt = evaluatedAt`.
4. Evaluate `committedTotal` against 50%, 80%, 100% thresholds (idempotent, monotonic; `uk_alerts_budget_type` prevents duplicate alerts).
5. Does **not** call back into Expense Service.

**Response:** `200 OK` or `204 No Content`

---

## 8. Gateway Route Configuration

| Route Pattern | Target Service | Auth Required |
|---|---|---|
| `/api/auth/**` | `user-service:8081` | No |
| `/api/users/**` | `user-service:8081` | Yes (Reactive JWT) |
| `/api/expenses/**` | `expense-service:8082` | Yes (Reactive JWT) |
| `/api/analytics/**` | `analytics-service:8083` | Yes (Reactive JWT) |
| `/api/groups/**` | `splitting-service:8084` | Yes (Reactive JWT) |
| `/api/budgets/**` | `alert-service:8085` | Yes (Reactive JWT) |
| `/api/alerts/**` | `alert-service:8085` | Yes (Reactive JWT) |

**Explicitly NOT routed:** `/internal/**` is never exposed on the Gateway (returns `404` or `403`).

---

## 9. Error Response Format & Standard Status Codes

```json
{
  "timestamp": "2026-11-28T09:15:00",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "details": [
    "title: must not be blank",
    "amount: must be greater than 0"
  ],
  "path": "/api/expenses"
}
```

| Code | Usage |
|---|---|
| 200 | Successful retrieval or update |
| 201 | Successful creation |
| 204 | Successful deletion (no body) |
| 400 | Validation error |
| 401 | Missing or invalid authentication |
| 403 | Forbidden (not owner / not group member / invalid service token) |
| 404 | Resource not found |
| 409 | Conflict (duplicate email, duplicate budget) |
| 500 | Internal server error |
| 503 | Upstream service or Gemini API unavailable |

---

## 10. Inter-Service Communication Flow

```mermaid
sequenceDiagram
    participant ES as Expense Service
    participant ALS as Alert Service
    participant AS as Analytics Service
    participant US as User Service
    participant SS as Splitting Service

    Note over ES,ALS: Expense CUD (after DB commit, bounded sync REST)
    ES->>ALS: POST /internal/alerts/evaluate (X-Service-Token + committedTotal)
    ALS-->>ES: 200 OK / 204 No Content (no callback to ES)

    Note over ALS,ES: Budget CUD / Reconciliation (user-initiated)
    ALS->>ES: GET /internal/expenses/category-total (Bearer JWT + X-Service-Token)
    ES-->>ALS: committed total

    Note over AS,ES: Analytics request
    AS->>ES: GET /internal/expenses/user (Bearer JWT + X-Service-Token)
    ES-->>AS: user expenses

    Note over SS,US: Group member addition
    SS->>US: GET /api/users/{id} (Bearer JWT)
    US-->>SS: public user info
```
