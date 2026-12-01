# Database Design — AI-Powered Expense Tracker

> **Status:** Days 1–4 schemas implemented across all five databases (`users_db`, `expenses_db`, `analytics_db`, `splitting_db`, `alerts_db`) via Flyway migrations (`spring-boot-starter-flyway` + `flyway-mysql`) on MySQL 8.4 LTS (running engine: 8.4.13, image `mysql:8.4`).

---

## 1. Design Principles

- **Service isolation**: Each service owns exactly one database with dedicated restricted credentials. No cross-database queries or foreign keys.
- **UUID primary keys**: `CHAR(36)` across all tables and JPA entities for readability and cross-service referencing.
- **BigDecimal / DECIMAL(12,2)**: All monetary values (with `DECIMAL(16,2)` for `budgets.last_evaluated_total` aggregate snapshot storage). Never `DOUBLE` or `FLOAT`.
- **Enum as STRING**: All enum columns stored as `VARCHAR` with application-level validation.
- **UTC timestamps & precision**: All `DATETIME` / `DATETIME(6)` columns store UTC values via Hibernate `hibernate.jdbc.time_zone: UTC` and `hibernate.type.java_time_use_direct_jdbc: true` (direct JDBC 4.2 `LocalDateTime` binding alongside `serverTimezone=UTC`). `analytics_db.ai_insights.generated_at` and all temporal columns in `alerts_db` use `DATETIME(6)` (microsecond precision), whereas `users_db`, `expenses_db`, and `splitting_db` use `DATETIME` (second precision with MySQL second-level rounding).
- **Foreign keys**: Only within a single service's database.
- **Indexes**: On frequently queried ownership (`user_id`), date, and category fields.
- **MySQL Versioning**: Runs MySQL 8.4.13 LTS under Docker tag `mysql:8.4` (floating minor-version tag tracking the stable 8.4 LTS branch). Authentication uses `caching_sha2_password`.

---

## 2. Database Inventory

| Database | Service | Credentials | Auth Plugin |
|---|---|---|---|
| users_db | User Service | `user_svc` / env-configured | `caching_sha2_password` |
| expenses_db | Expense Service | `expense_svc` / env-configured | `caching_sha2_password` |
| analytics_db | Analytics Service | `analytics_svc` / env-configured | `caching_sha2_password` |
| splitting_db | Splitting Service | `splitting_svc` / env-configured | `caching_sha2_password` |
| alerts_db | Alert Service | `alert_svc` / env-configured | `caching_sha2_password` |

---

## 3. Schema Definitions

### 3.1 users_db

#### Table: `users`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK | UUID |
| full_name | VARCHAR(100) | NOT NULL | |
| email | VARCHAR(255) | NOT NULL, UNIQUE | Lowercase, validated format |
| password_hash | VARCHAR(255) | NOT NULL | BCrypt hash |
| created_at | DATETIME | NOT NULL, DEFAULT CURRENT_TIMESTAMP | UTC |
| updated_at | DATETIME | NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | UTC |

**Indexes:**
- `uk_users_email` — UNIQUE on `email`

---

### 3.2 expenses_db

#### Table: `expenses`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK | UUID |
| user_id | CHAR(36) | NOT NULL | Owner (from JWT `sub`, not FK) |
| title | VARCHAR(200) | NOT NULL | |
| amount | DECIMAL(12,2) | NOT NULL, CHECK (`amount > 0`) | INR |
| category | VARCHAR(50) | NOT NULL | Enum string |
| description | VARCHAR(500) | | Optional |
| expense_date | DATE | NOT NULL | Calendar date of expense |
| created_at | DATETIME | NOT NULL, DEFAULT CURRENT_TIMESTAMP | UTC |
| updated_at | DATETIME | NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | UTC |

**Valid categories:** `FOOD`, `TRANSPORT`, `SHOPPING`, `BILLS`, `ENTERTAINMENT`, `HEALTH`, `EDUCATION`, `TRAVEL`, `OTHER`

**Indexes:**
- `idx_expenses_user_id` — on `user_id`
- `idx_expenses_user_category` — on `(user_id, category)`
- `idx_expenses_user_date` — on `(user_id, expense_date)`

---

### 3.3 analytics_db

#### Table: `ai_insights`

Flyway Migration: `V1__create_ai_insights_table.sql`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK (`pk_ai_insights`) | UUID |
| user_id | CHAR(36) | NOT NULL | Owner user ID |
| month | VARCHAR(7) | NOT NULL | Format: `YYYY-MM` |
| insight_text | TEXT | NOT NULL | Gemini-generated analysis narrative |
| recommendations | JSON | NOT NULL | Native MySQL JSON Array of 1 to 5 actionable budgeting suggestions |
| summary_data | JSON | NOT NULL | Native MySQL JSON Object storing historical financial aggregates snapshot |
| model | VARCHAR(100) | NOT NULL | Gemini model used (e.g. `gemini-3.5-flash-lite`) |
| generated_at | DATETIME(6) | NOT NULL | UTC microsecond-precision timestamp |

**Indexes:**
- `idx_insights_user_generated` — on `(user_id, generated_at DESC, id DESC)`
- `idx_insights_user_month_generated` — on `(user_id, month, generated_at DESC, id DESC)`

**Notes:**
- This table stores generated AI insights and immutable historical financial snapshots only, not raw expense data.
- Expense data is fetched on-demand from Expense Service via internal REST call (`/internal/expenses/user`).
- `summary_data` stores the exact deterministic input snapshot sent to Gemini. Subsequent additions or deletions of expenses for that month do not alter the stored snapshot (immutable audit history).
- `recommendations` are persisted as a native MySQL JSON array and mapped to Java `List<String>`.
- Native MySQL `JSON_TYPE` confirmed as `ARRAY` for recommendations and `OBJECT` for summary_data.
- Multi-column descending composite indexes match the pagination and sorting patterns (`generated_at DESC, id DESC`).

---

### 3.4 splitting_db

Flyway Migration: `V1__init_splitting_schema.sql`

#### Table: `expense_groups`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK (`pk_expense_groups`) | UUID |
| name | VARCHAR(100) | NOT NULL | Group name |
| created_by | CHAR(36) | NOT NULL | Creator user ID |
| created_at | DATETIME | NOT NULL, DEFAULT CURRENT_TIMESTAMP | UTC |

**Indexes:**
- `idx_groups_created_by` — on `created_by`

#### Table: `group_members`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK (`pk_group_members`) | UUID |
| group_id | CHAR(36) | NOT NULL, FK → expense_groups(id) | |
| user_id | CHAR(36) | NOT NULL | Member user ID |
| joined_at | DATETIME | NOT NULL, DEFAULT CURRENT_TIMESTAMP | UTC |

**Constraints:**
- `uk_group_members_group_user` — UNIQUE on `(group_id, user_id)`
- FK: `group_id` → `expense_groups(id)` ON DELETE CASCADE

**Indexes:**
- `idx_group_members_user_id` — on `user_id`

#### Table: `shared_expenses`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK (`pk_shared_expenses`) | UUID |
| group_id | CHAR(36) | NOT NULL, FK → expense_groups(id) | |
| paid_by | CHAR(36) | NOT NULL | Payer user ID |
| title | VARCHAR(200) | NOT NULL | |
| total_amount | DECIMAL(12,2) | NOT NULL, CHECK (`total_amount > 0`) | INR |
| split_type | VARCHAR(20) | NOT NULL, DEFAULT 'EQUAL' | Only `EQUAL` in V1 |
| expense_date | DATE | NOT NULL | |
| created_at | DATETIME | NOT NULL, DEFAULT CURRENT_TIMESTAMP | UTC |

**Constraints:**
- FK: `group_id` → `expense_groups(id)` ON DELETE CASCADE

**Indexes:**
- `idx_shared_expenses_group_id` — on `group_id`
- `idx_shared_expenses_paid_by` — on `paid_by`

#### Table: `expense_splits`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK (`pk_expense_splits`) | UUID |
| shared_expense_id | CHAR(36) | NOT NULL, FK → shared_expenses(id) | |
| user_id | CHAR(36) | NOT NULL | Participant user ID |
| amount_owed | DECIMAL(12,2) | NOT NULL, CHECK (`amount_owed >= 0`) | Individual share (exact paise allocation) |

**Constraints:**
- FK: `shared_expense_id` → `shared_expenses(id)` ON DELETE CASCADE
- `uk_splits_expense_user` — UNIQUE on `(shared_expense_id, user_id)`

**Indexes:**
- `idx_expense_splits_user_id` — on `user_id`

---

### 3.5 alerts_db

Flyway Migration: `V1__init_alert_schema.sql`

#### Table: `budgets`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK | UUID |
| user_id | CHAR(36) | NOT NULL | Owner |
| category | VARCHAR(50) | NOT NULL | Expense category |
| monthly_limit | DECIMAL(12,2) | NOT NULL, CHECK (`monthly_limit > 0`) | INR |
| month | VARCHAR(7) | NOT NULL | Format: `YYYY-MM` |
| last_evaluated_total | DECIMAL(16,2) | NOT NULL, DEFAULT 0.00, CHECK (`last_evaluated_total >= 0`) | INR, latest accepted cumulative spending total evaluated |
| last_evaluated_at | DATETIME(6) | NULL | UTC microsecond-precision timestamp of latest committed total evaluated; prevents stale/out-of-order updates |
| created_at | DATETIME(6) | NOT NULL, DEFAULT CURRENT_TIMESTAMP(6) | UTC microsecond precision |
| updated_at | DATETIME(6) | NOT NULL, DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) | UTC microsecond precision |

**Constraints:**
- `uk_budgets_user_category_month` — UNIQUE on `(user_id, category, month)`

**Indexes:**
- `idx_budgets_user_id` — on `user_id`
- `idx_budgets_user_month` — on `(user_id, month)`

#### Table: `alerts`

| Column | Type | Constraints | Notes |
|---|---|---|---|
| id | CHAR(36) | PK | UUID |
| user_id | CHAR(36) | NOT NULL | Owner |
| budget_id | CHAR(36) | NOT NULL, FK → budgets(id) | |
| message | VARCHAR(500) | NOT NULL | Alert text |
| alert_type | VARCHAR(20) | NOT NULL | `THRESHOLD_50`, `THRESHOLD_80`, `THRESHOLD_100` |
| triggered_at | DATETIME(6) | NOT NULL, DEFAULT CURRENT_TIMESTAMP(6) | UTC microsecond precision |
| is_read | BOOLEAN | NOT NULL, DEFAULT FALSE | |

**Constraints:**
- FK: `budget_id` → `budgets(id)` ON DELETE CASCADE
- `uk_alerts_budget_type` — UNIQUE on `(budget_id, alert_type)` — prevents duplicate threshold alerts

**Indexes:**
- `idx_alerts_user_id` — on `user_id`
- `idx_alerts_user_read` — on `(user_id, is_read)`

---

## 4. ER Diagrams

### 4.1 Users Database

```mermaid
erDiagram
    USERS {
        CHAR_36 id PK
        VARCHAR full_name
        VARCHAR email UK
        VARCHAR password_hash
        DATETIME created_at
        DATETIME updated_at
    }
```

### 4.2 Expenses Database

```mermaid
erDiagram
    EXPENSES {
        CHAR_36 id PK
        CHAR_36 user_id
        VARCHAR title
        DECIMAL amount
        VARCHAR category
        VARCHAR description
        DATE expense_date
        DATETIME created_at
        DATETIME updated_at
    }
```

### 4.3 Splitting Database

```mermaid
erDiagram
    EXPENSE_GROUPS ||--o{ GROUP_MEMBERS : "has members"
    EXPENSE_GROUPS ||--o{ SHARED_EXPENSES : "has expenses"
    SHARED_EXPENSES ||--o{ EXPENSE_SPLITS : "split among"

    EXPENSE_GROUPS {
        CHAR_36 id PK
        VARCHAR name
        CHAR_36 created_by
        DATETIME created_at
    }

    GROUP_MEMBERS {
        CHAR_36 id PK
        CHAR_36 group_id FK
        CHAR_36 user_id
        DATETIME joined_at
    }

    SHARED_EXPENSES {
        CHAR_36 id PK
        CHAR_36 group_id FK
        CHAR_36 paid_by
        VARCHAR title
        DECIMAL total_amount
        VARCHAR split_type
        DATE expense_date
        DATETIME created_at
    }

    EXPENSE_SPLITS {
        CHAR_36 id PK
        CHAR_36 shared_expense_id FK
        CHAR_36 user_id
        DECIMAL amount_owed
    }
```

### 4.4 Alerts Database

```mermaid
erDiagram
    BUDGETS ||--o{ ALERTS : "triggers"

    BUDGETS {
        CHAR_36 id PK
        CHAR_36 user_id
        VARCHAR category
        DECIMAL monthly_limit
        VARCHAR month
        DECIMAL last_evaluated_total
        DATETIME_6 last_evaluated_at
        DATETIME_6 created_at
        DATETIME_6 updated_at
    }

    ALERTS {
        CHAR_36 id PK
        CHAR_36 user_id
        CHAR_36 budget_id FK
        VARCHAR message
        VARCHAR alert_type
        DATETIME_6 triggered_at
        BOOLEAN is_read
    }
```

---

## 5. Cross-Service Data References

Services reference user IDs from other services as plain `CHAR(36)` values, **not as foreign keys**. Data consistency is maintained at the application level:

| Referencing Table | Column | References |
|---|---|---|
| expenses.user_id | CHAR(36) | users.id (via JWT `sub`) |
| ai_insights.user_id | CHAR(36) | users.id (via JWT `sub`) |
| expense_groups.created_by | CHAR(36) | users.id (via JWT `sub`) |
| group_members.user_id | CHAR(36) | users.id (validated via REST) |
| shared_expenses.paid_by | CHAR(36) | users.id (validated as group member) |
| expense_splits.user_id | CHAR(36) | users.id (validated as group member) |
| budgets.user_id | CHAR(36) | users.id (via JWT `sub`) |
| alerts.user_id | CHAR(36) | users.id (via JWT `sub`) |

---

## 6. Calendar Month Convention

- Format: `YYYY-MM` (e.g., `2026-11`)
- Stored as `VARCHAR(7)`
- Monthly filtering uses the `expense_date` column, selecting all dates within the calendar month
- Budget month represents the calendar month the budget applies to
- Analytics monthly calculations cover the full calendar month

---

## 7. Data Separation & Duplicate Expense Policy

- **Personal expenses** (`expense-service`) and **shared expenses** (`splitting-service`) are separate ledgers.
- Analytics and budgets operate on personal expenses only.
- If a user wants to track their personal share of a group expense in analytics, they must manually record it as a separate personal expense.
- **Duplicate Expense Limitation:** Separate ledgers prevent automatic cross-ledger double counting, **but repeated client `POST /api/expenses` or `POST /api/groups/{id}/expenses` requests can still create duplicate records** because Version 1 does not implement an idempotency-key framework. This is a documented V1 limitation.
