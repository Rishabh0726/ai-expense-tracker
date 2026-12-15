# AI-Powered Expense Tracker

> **Project Status:** Backend Days 1–5 implementation, testing, and documentation milestones complete (**544 passing automated tests**: 536 final post-hardening default regression tests + 8 previously verified isolated real-MySQL integration tests; 7 healthy Docker containers; live ledger isolation; **16/16** interactive Swagger UI checks; Postman v2.1 collection statically validated for 32 public operations). A React + TypeScript browser client is available in `frontend/`; see the [Milestone Tracker](docs/milestone-tracker.md) for its scope and verification. Final local commit and GitHub push remain pending owner action.

A personal finance platform with a Java 21 / Spring Boot 4 microservices backend and a React + TypeScript browser client. It supports personal expense management, deterministic spending analytics, AI-generated financial insights, Splitwise-style group expense splitting with exact integer-paise arithmetic, and monthly category budget threshold alerts.

---

## Problem Statement

Personal finance tools often conflate individual budgets with shared group bills, suffer from floating-point rounding drift during bill splitting, or tightly couple core transaction writes to external AI/notification outages. This platform separates personal and shared financial ledgers across domain-owned services, enforces exact `BigDecimal` / integer-paise math, validates JWTs consistently at both the edge gateway and each service, and degrades gracefully when downstream dependencies are unavailable.

---

## System Architecture

```mermaid
graph TB
    Client["Browser Web Client / Postman / Swagger UI"]

    subgraph Gateway["API Gateway :8080 (Published to 127.0.0.1:8080)"]
        GW["Spring Cloud Gateway WebFlux<br/>Reactive JWT Validation + Route Filtering"]
    end

    subgraph Services["Business Microservices (Internal Docker Network)"]
        US["User Service :8081"]
        ES["Expense Service :8082"]
        AS["Analytics Service :8083"]
        SS["Splitting Service :8084"]
        ALS["Alert Service :8085"]
    end

    subgraph DB["MySQL 8.4 LTS Instance :3306"]
        UDB["users_db"]
        EDB["expenses_db"]
        ADB["analytics_db"]
        SDB["splitting_db"]
        ALDB["alerts_db"]
    end

    GEMINI["Google Gemini REST API<br/>(gemini-3.5-flash-lite)"]

    Client -->|"HTTP :8080"| GW
    GW --> US
    GW --> ES
    GW --> AS
    GW --> SS
    GW --> ALS

    US --> UDB
    ES --> EDB
    AS --> ADB
    SS --> SDB
    ALS --> ALDB

    AS -->|"Internal REST: GET /internal/expenses/user"| ES
    ES -->|"Post-Commit Bounded REST: POST /internal/alerts/evaluate"| ALS
    ALS -->|"Internal REST: GET /internal/expenses/category-total"| ES
    SS -->|"REST: GET /api/users/{id}"| US
    AS -->|"REST (RestClient): Structured Insights"| GEMINI
```

---

## Microservices Inventory

| Component | Internal Port | Host Port | Database | Core Responsibility |
|---|---:|---:|---|---|
| **API Gateway** | `8080` | `127.0.0.1:8080` | None | Single public entry point, reactive JWT verification, timeout routing, Swagger aggregation |
| **User Service** | `8081` | None (Internal) | `users_db` | User registration (`BCrypt`), HS256 JWT issuance (`NimbusJwtEncoder`), profile management |
| **Expense Service** | `8082` | None (Internal) | `expenses_db` | Personal expense CRUD, filtering, internal analytics/budget reads, post-commit alert push |
| **Analytics Service** | `8083` | None (Internal) | `analytics_db` | Deterministic monthly/category analytics, Gemini REST insights, native MySQL JSON snapshots |
| **Splitting Service** | `8084` | None (Internal) | `splitting_db` | Group creation, member validation, integer-paise equal splits, net balances, settlements |
| **Alert Service** | `8085` | None (Internal) | `alerts_db` | Monthly category budgets, `50%` / `80%` / `100%` monotonic alerts, reconciliation, read tracking |
| **MySQL 8.4 LTS** | `3306` | None (Internal) | All 5 schemas | Dedicated relational engine (`8.4.13`) with per-service least-privilege credentials |

---

## Technology Stack & Versions

| Layer | Technology / Version | Notes |
|---|---|---|
| Language Runtime | **Java 21 LTS** (Eclipse Temurin) | Records, pattern matching, explicit `-javaagent` Mockito test support |
| Application Framework | **Spring Boot 4.0.10** | Modular starters (`webmvc`, `flyway`, `data-jpa`), Jakarta EE 11, Jackson 3 (`tools.jackson.*`) |
| API Gateway | **Spring Cloud 2025.1.5** (`Oakwood`) | `spring-cloud-starter-gateway-server-webflux` (reactive Netty) |
| Security / JWT | **Spring Security OAuth2 Resource Server** | `NimbusJwtEncoder` / `NimbusJwtDecoder` / `NimbusReactiveJwtDecoder` (HS256) |
| Persistence / ORM | **Hibernate ORM 7.2 (`7.2.25.Final`)** | `ddl-auto=validate`, `hibernate.jdbc.time_zone=UTC`, `hibernate.type.java_time_use_direct_jdbc=true` |
| Database | **MySQL 8.4 LTS** (`mysql:8.4`, engine `8.4.13`) | 5 logically isolated schemas, `caching_sha2_password`, `utf8mb4_unicode_ci` |
| Schema Migrations | **Flyway** (`spring-boot-starter-flyway` + `flyway-mysql`) | Versioned `V1__*.sql` SQL migrations per service |
| AI Integration | **Google Gemini REST API** (`gemini-3.5-flash-lite`) | Direct Spring `RestClient` with JSON Schema structured output (no external AI SDK) |
| Browser Client | **React 19.3.1 + TypeScript 5.7.3 + Vite 6.4.6** | Responsive client; lockfile pins dependency resolution |
| API Documentation | **Springdoc OpenAPI `3.0.3`** | `webmvc-ui` per business service + Gateway `webflux-ui` aggregator |
| Build & Containers | **Maven `3.9.9`** (`mvnw`) & **Docker Compose v2** | Independent Maven Wrapper builds and multi-stage Alpine runtime containers |

---

## Key Capabilities Implemented

### 1. User Authentication & Expense Management
- User registration (`POST /api/auth/register`) with BCrypt hashing (`BCryptPasswordEncoder`) and login (`POST /api/auth/login`) issuing 1-hour HS256 JWTs whose `sub` claim carries the user UUID.
- Personal expense CRUD (`POST/GET/PUT/DELETE /api/expenses/**`) with 9 categories (`FOOD`, `TRANSPORT`, `SHOPPING`, `BILLS`, `ENTERTAINMENT`, `HEALTH`, `EDUCATION`, `TRAVEL`, `OTHER`), monetary bounds (`DECIMAL(12,2)`, INR), pagination, and ownership isolation (`404 Not Found` on cross-user expense lookup to prevent ID enumeration).

### 2. Financial Analytics & Google Gemini Insights
- Deterministic metrics computed in Java using `BigDecimal`: monthly totals, daily average spending, category breakdowns, top categories, and month-over-month comparisons (`/api/analytics/summary`, `/monthly`, `/categories`, `/top-categories`).
- AI insight generation (`POST /api/analytics/insights`) via direct Spring `RestClient` calls to Gemini `gemini-3.5-flash-lite` (3s connect / 40s read timeouts; 60s Gateway route timeout), persisting immutable `summary_data` and `recommendations` as native MySQL JSON columns in `analytics_db`.
- Paginated historical insight retrieval (`GET /api/analytics/insights`) directly from `analytics_db`, decoupling saved snapshots from subsequent expense edits and remaining operational if Gemini is unreachable (returning sanitized `503 Service Unavailable` only for new generation requests).

### 3. Group Expense Splitting & Settlement Suggestions
- Shared groups (`POST/GET /api/groups/**`), creator-controlled member addition validated against User Service (`GET /api/users/{id}`), and atomic shared expense + split creation (`POST /api/groups/{id}/expenses`).
- **Exact integer-paise equal splitting**: `totalAmount` is converted to `long` paise (`movePointRight(2)`), divided across lexicographically sorted participant UUIDs, and the remainder (`totalPaise % N`) is distributed `+1` paisa each to the first `remainder` participants (`1000.00 / 3` -> `333.34`, `333.33`, `333.33`).
- Net balances (`totalPaid - totalOwed`, zero-sum across members) and greedy simplified debt settlement suggestions (`GET /api/groups/{id}/balances`, `/settlements`). Shared group expenses live strictly in `splitting_db` and never double-count in personal expenses, analytics, or budgets.

### 4. Budget Management & Threshold Alerts
- Monthly per-category budgets (`POST/GET/PUT/DELETE /api/budgets/**`) with unique `(user_id, category, month)` enforcement (`409 Conflict` on duplicates) and cascading alert deletion.
- Threshold evaluation at **50% (`THRESHOLD_50`)**, **80% (`THRESHOLD_80`)**, and **100% (`THRESHOLD_100`)** via monotonic, deduplicated alerts (`uk_alerts_budget_type`) with pessimistic row locking (`SELECT ... FOR UPDATE`) and stale-snapshot timestamp ordering (`last_evaluated_at`, `DATETIME(6)`).
- After an expense CUD transaction commits, Expense Service synchronously notifies `POST /internal/alerts/evaluate` (bounded 2s connect / 3s read timeouts) inside a fault-tolerant `try/catch` block so Alert Service outages never fail committed expenses; missed updates reconcile on demand during `GET /api/budgets`.

### 5. Browser Finance Workspace
- Sign in or create an account, then review monthly spending, recent transactions, category trends, budgets, alerts, shared groups, settlements, AI insights, and profile details in a responsive dashboard.
- Personal expenses and shared group ledgers remain distinct in both the UI and backend.
- JWTs are kept in the current browser session and sent only to public API Gateway routes.

---

## Security & Database Isolation Architecture

- **Defense-in-Depth JWT Validation**: API Gateway validates JWT signature, expiration, issuer (`iss`), audience (`aud`), and UUID `sub` reactively before forwarding `Authorization: Bearer <token>`, and every downstream resource service validates the JWT again independently (never trusting client identity headers).
- **Protected Internal Endpoints (`/internal/**`)**: Explicitly excluded from API Gateway routing (never reachable externally via `:8080`). Direct internal service endpoints enforce an `@Order(1)` Spring Security filter chain validating `X-Service-Token` against `INTERNAL_SERVICE_SECRET` via constant-time `MessageDigest.isEqual`, with user-scoped reads (`/internal/expenses/**`) additionally requiring a valid forwarded user JWT.
- **Logical Database Isolation**: Single MySQL 8.4 instance (`mysql` container, internal network only) hosting five isolated schemas (`users_db`, `expenses_db`, `analytics_db`, `splitting_db`, `alerts_db`), each restricted to its own service account (`user_svc`, `expense_svc`, `analytics_svc`, `splitting_svc`, `alert_svc`) using `caching_sha2_password` with zero cross-schema grants.
- **Consistent UTC Persistence**: All five JPA-backed services configure `hibernate.jdbc.time_zone: UTC` and `hibernate.type.java_time_use_direct_jdbc: true` alongside `serverTimezone=UTC`, ensuring `LocalDateTime` values bind via JDBC 4.2 without JVM-timezone shift even on non-UTC hosts.

---

## Public API Overview

All public endpoints are accessed via the API Gateway at `http://localhost:8080`:

| Service | Method & Path | Auth | Purpose |
|---|---|---|---|
| **User Service** | `POST /api/auth/register` | Public | Register a new user account |
| | `POST /api/auth/login` | Public | Authenticate and receive HS256 JWT |
| | `GET` / `PUT /api/users/me` | Bearer JWT | Get or update current user profile |
| | `GET /api/users/{id}` | Bearer JWT | Limited public profile lookup (`id`, `fullName`) |
| **Expense Service** | `POST /api/expenses` | Bearer JWT | Create personal expense (`201`) + post-commit alert push |
| | `GET /api/expenses` | Bearer JWT | List paginated expenses (`page`, `size`) |
| | `GET` / `PUT` / `DELETE /api/expenses/{id}` | Bearer JWT | Read, update, or delete owned expense |
| | `GET /api/expenses/category/{category}` | Bearer JWT | Filter expenses by category |
| | `GET /api/expenses/monthly?month=YYYY-MM` | Bearer JWT | Filter expenses by calendar month |
| **Analytics Service** | `GET /api/analytics/summary` | Bearer JWT | Monthly total, average, top category, MoM comparison |
| | `GET /api/analytics/monthly` | Bearer JWT | Multi-month spending trend (`1–12` months, 70s timeout) |
| | `GET /api/analytics/categories` | Bearer JWT | Category totals & share percentages |
| | `GET /api/analytics/top-categories` | Bearer JWT | Top `limit` spending categories |
| | `POST /api/analytics/insights` | Bearer JWT | Generate & persist Gemini AI insight (`201`, 60s timeout) |
| | `GET /api/analytics/insights` | Bearer JWT | Retrieve paginated insight snapshots (`analytics_db` only) |
| **Splitting Service** | `POST /api/groups` & `GET /api/groups` | Bearer JWT | Create group (creator auto-added) / list user groups |
| | `GET /api/groups/{id}` | Bearer JWT | Group details & members (members only) |
| | `POST /api/groups/{id}/members` | Bearer JWT | Add validated platform user (creator only) |
| | `POST /api/groups/{id}/expenses` & `GET .../expenses` | Bearer JWT | Record or list equal-split group expenses |
| | `GET /api/groups/{id}/balances` | Bearer JWT | Net member balances (`sum = 0.00`) |
| | `GET /api/groups/{id}/settlements` | Bearer JWT | Simplified settlement suggestions |
| **Alert Service** | `POST /api/budgets` & `GET /api/budgets` | Bearer JWT | Create monthly category budget / list & reconcile |
| | `PUT /api/budgets/{id}` & `DELETE /api/budgets/{id}` | Bearer JWT | Update limit (`200`) or delete budget + cascade alerts (`204`) |
| | `GET /api/alerts` | Bearer JWT | List alert history (optional `unreadOnly=true`) |
| | `PATCH /api/alerts/{id}/read` | Bearer JWT | Mark alert as read (idempotent `200`) |

Detailed payloads and internal endpoints (`/internal/**`) are documented in [API Contracts](docs/api-contracts.md).

## Run the Browser Client

Start the backend using the Docker Compose steps above, then start the client from a separate terminal:

```powershell
cd frontend
npm ci
npm run dev
```

Open `http://127.0.0.1:5173`. Vite proxies `/api/**` to `http://127.0.0.1:8080` by default. To use another Gateway address, set `VITE_API_PROXY_TARGET` in `frontend/.env.local` (this file is ignored by Git). The frontend is a separate development server and is not part of Docker Compose.

---

## Local Setup (Docker Compose)

### Prerequisites
- **Java 21 LTS** (Eclipse Temurin)
- **Node.js 20+ and npm** (browser client)
- **Docker Desktop** (with Docker Compose v2)
- **Maven 3.9+** (or included `mvnw` / `mvnw.cmd` wrappers)
- **Google Gemini API Key** (optional; required only for `POST /api/analytics/insights`)

### 1. Configure Environment Variables
Copy `.env.example` to `.env` and replace all placeholder passwords/secrets:

```bash
cp .env.example .env
```

Recommended overrides in `.env`:
- Set strong non-default passwords for `MYSQL_ROOT_PASSWORD`, `USER_DB_PASSWORD`, `EXPENSE_DB_PASSWORD`, `ANALYTICS_DB_PASSWORD`, `SPLITTING_DB_PASSWORD`, and `ALERT_DB_PASSWORD`.
- Set a Base64-encoded 256-bit+ `JWT_SECRET` and a random `INTERNAL_SERVICE_SECRET`.
- `ALERT_SERVICE_ENABLED=true` is preconfigured in `.env.example` (matching Docker Compose's `${ALERT_SERVICE_ENABLED:-true}`) so Expense Service notifies Alert Service after expense CUD commits.
- Set `GEMINI_API_KEY` if testing `POST /api/analytics/insights` (if omitted, `analytics-service` still boots cleanly and returns sanitized `503` on new generation requests while deterministic analytics and saved history continue working).

### 2. Build and Start All 7 Containers
```bash
docker compose up --build -d
docker compose ps
```

All seven containers (`expense-tracker-mysql`, `expense-tracker-user-service`, `expense-tracker-expense-service`, `expense-tracker-analytics-service`, `expense-tracker-splitting-service`, `expense-tracker-alert-service`, `expense-tracker-api-gateway`) should report `Up (healthy)` with only `127.0.0.1:8080` published to the host.

> **Note:** Flyway community edition logs a compatibility notice on MySQL `8.4.13`; all `V1__*.sql` migrations apply cleanly and pass Hibernate `ddl-auto=validate`.

### 3. Access Swagger UI & OpenAPI Specs
- **Centralized Gateway Swagger UI:** `http://127.0.0.1:8080/swagger-ui.html` (five service definitions covering 32 public operations; zero `/internal/**` endpoints exposed)
- **Swagger UI Note:** Switching between service definitions in the top-right dropdown resets Swagger UI's in-memory `bearerAuth` token, so re-click **Authorize** when switching to another service definition.
- **Service OpenAPI JSON via Gateway:**
  - `http://127.0.0.1:8080/v3/api-docs/user-service`
  - `http://127.0.0.1:8080/v3/api-docs/expense-service`
  - `http://127.0.0.1:8080/v3/api-docs/analytics-service`
  - `http://127.0.0.1:8080/v3/api-docs/splitting-service`
  - `http://127.0.0.1:8080/v3/api-docs/alert-service`

### 4. Postman Collection Import & Usage
- Import [ai-expense-tracker.postman_collection.json](postman/ai-expense-tracker.postman_collection.json) into Postman (Collection v2.1, 5 folders, 32 public operations; statically validated against service controllers, not runtime-executed via Postman).
- Default `baseUrl` is `http://127.0.0.1:8080` with collection-level Bearer auth (`{{jwtToken}}`).
- Update collection variables (`userEmail`, `userPassword`, `userFullName`, `month`, `expenseDate`) if needed, run **1. User Service → Register User** (`noauth`), then run **Login User (Captures JWT)** (`noauth`) to populate `{{jwtToken}}` automatically.
- Authenticated requests inherit `{{jwtToken}}` and capture created resource IDs (`userId`, `expenseId`, `groupId`, `budgetId`, `alertId`). For group member/split requests, set `{{memberUserId}}` to a second registered user's UUID.
- **Generate AI Insights** (`POST /api/analytics/insights`) is optional, clearly labeled `[Optional - Consumes Gemini Quota]`, and requires a valid `GEMINI_API_KEY` plus recorded expenses in the target month.

---

## Testing Guide & Verified Results

### Standard Automated Regression Suite (No Running Database Required)
Run from each service directory (or root using Maven per service):

```powershell
# PowerShell (Windows) / substitute ./mvnw on Linux/macOS
cd user-service;      .\mvnw.cmd test
cd ..\expense-service; .\mvnw.cmd test
cd ..\analytics-service; .\mvnw.cmd test
cd ..\splitting-service; .\mvnw.cmd test
cd ..\alert-service;  .\mvnw.cmd test
cd ..\api-gateway;    .\mvnw.cmd test
```

Real-MySQL rollback tests are tagged `@Tag("mysql-rollback")` and excluded by default so standard builds remain self-contained.

### Isolated Real-MySQL Transaction Rollback Tests (`-Pmysql-rollback`)
To verify real MySQL `8.4` transaction participation, SQL flush (`EntityManager.flush()`), exception rollback, and direct JDBC 4.2 UTC `LocalDateTime` persistence against an isolated ephemeral container (without touching development volumes or credentials):

1. Start an isolated `mysql:8.4` test container bound to `127.0.0.1:3308` using `--tmpfs`:
   ```powershell
   $env:ROLLBACK_MYSQL_ROOT_PASSWORD = "<ephemeral-root-password>"
   $env:ROLLBACK_MYSQL_USER = "rollback_test_user"
   $env:ROLLBACK_MYSQL_PASSWORD = "<ephemeral-test-password>"

   docker run -d --name expense-tracker-rollback-mysql `
     -p 127.0.0.1:3308:3306 --tmpfs /var/lib/mysql `
     -e MYSQL_ROOT_PASSWORD=$env:ROLLBACK_MYSQL_ROOT_PASSWORD mysql:8.4
   ```
2. Create `expenses_rollback_test`, `splitting_rollback_test`, and `alerts_rollback_test` and grant privileges to `$env:ROLLBACK_MYSQL_USER` (as detailed in [Development Guidelines](docs/development-guidelines.md)).
3. Run the opt-in profile in each rollback-tested service:
   ```powershell
   cd expense-service;   .\mvnw.cmd test -Pmysql-rollback
   cd ..\splitting-service; .\mvnw.cmd test -Pmysql-rollback
   cd ..\alert-service;  .\mvnw.cmd test -Pmysql-rollback
   ```
4. Remove the ephemeral container and clear session variables when finished (`docker rm -f expense-tracker-rollback-mysql`).

### Confirmed Test Baseline (**544 Passing Tests**)

| Suite Type | Scope | Passing Tests |
|---|---|---:|
| Unit / WebMvc / Context (`mvnw test`) | `user-service` | 29 |
| Unit / WebMvc / Context (`mvnw test`) | `expense-service` | 115 |
| Unit / WebMvc / Context (`mvnw test`) | `analytics-service` | 130 |
| Unit / WebMvc / Context (`mvnw test`) | `splitting-service` | 140 |
| Unit / WebMvc / Context (`mvnw test`) | `alert-service` | 104 |
| Unit / Reactive Route (`mvnw test`) | `api-gateway` | 18 |
| **Subtotal — Unit / Slice / Context** | **All 6 applications** | **536** |
| Real-MySQL Rollback & Control (`-Pmysql-rollback`) | `expense-service` (`ExpenseMySqlRollbackTest`) | 2 |
| Real-MySQL Atomic Rollback & Control (`-Pmysql-rollback`) | `splitting-service` (`SplittingMySqlRollbackTest`) | 2 |
| Real-MySQL Atomic Rollback & Control (`-Pmysql-rollback`) | `alert-service` (`AlertMySqlRollbackTest`) | 4 |
| **Subtotal — Real-MySQL Integration** | **Expense, Splitting, Alert** | **8** |
| **Confirmed Cumulative Total** | | **544** |

---

## Architecture Trade-Offs, Limitations & Verification Honesty

- **No Bank or Payment Integration**: The browser client records information entered by the user; it does not connect to banks, initiate payments, or move money (settlements are suggestions only).
- **No Email/SMS Delivery or Async Brokers**: Threshold alerts are persisted in `alerts_db` and served via REST (`GET /api/alerts`, `PATCH /api/alerts/{id}/read`); Expense-to-Alert evaluation uses bounded synchronous REST (`RestClient`) rather than Kafka/RabbitMQ, relying on `GET /api/budgets` reconciliation if Alert Service was temporarily unreachable.
- **HS256 Shared JWT Secret**: Chosen for simple stateless Gateway + service validation without JWKS calls; production hardening would migrate to asymmetric RS256/ES256.
- **No Request Idempotency Keys**: Ledger separation prevents group splits from polluting personal budgets/analytics, but repeated client `POST /api/expenses` or `POST /api/groups/{id}/expenses` calls can still create duplicate entries in V1.
- **Analytics Monthly Trend Trade-Off**: `GET /api/analytics/monthly` performs sequential per-month internal calls (up to 12 months), mitigated by a dedicated 70s Gateway route timeout.
- **Known Test & Verification Scope Boundaries**:
  - `user-service` and `analytics-service` raw UTC MySQL persistence has not yet been independently tested on a non-UTC JVM (though both align on `hibernate.jdbc.time_zone: UTC` and `hibernate.type.java_time_use_direct_jdbc: true`).
  - Transaction rollback suites prove local Spring/Hibernate/MySQL ACID rollback participation across `PROPAGATION_REQUIRED` and `ISOLATION_REPEATABLE_READ` boundaries, not exhaustive infrastructure failure modes or full multi-node concurrency load testing.
  - No public user-deletion or group-deletion endpoints exist in V1 (`users_db` and `splitting_db` synthetic verification accounts/groups are retained rather than deleted via SQL).
  - Rebuilt containers passed focused Day 5B runtime E2E verification (including personal/shared ledger isolation: an INR 1000.00 shared expense left INR 600.00 personal expenses, analytics, budget spent, and `THRESHOLD_50` alert unchanged) and **16/16** interactive Swagger UI checks; final post-hardening **536-test** default Maven regression passed (`544` cumulative with the `8` real-MySQL tests); [ai-expense-tracker.postman_collection.json](postman/ai-expense-tracker.postman_collection.json) was statically validated (not runtime-executed in Postman), and GitHub push remains pending.

---

## Project Documentation

| Document | Purpose |
|---|---|
| [Project Blueprint](docs/project-blueprint.md) | System overview, non-goals, architecture diagram, and service responsibilities |
| [Technical Decisions](docs/technical-decisions.md) | Stack versions, Spring Boot 4 / Hibernate 7.2 UTC decisions, Gemini & Gateway trade-offs |
| [Database Design](docs/database-design.md) | Five-database schemas, precision conventions, ER diagrams, ledger isolation |
| [API Contracts](docs/api-contracts.md) | Public & `/internal/**` endpoints, status codes, DTOs, sequence flows |
| [Development Guidelines](docs/development-guidelines.md) | Spring Boot 4 conventions, security rules, paise math, testing standards |
| [Milestone Tracker](docs/milestone-tracker.md) | Day-by-day status, verification evidence, findings, and Day 5 checklist |
| [Browser Frontend](frontend/) | React + TypeScript account and expense workspace |
| [Agent Rules](AGENTS.md) | Permanent repository architecture and engineering constraints |

---

## License

Developed for educational and portfolio demonstration purposes. Third-party dependencies remain under their respective open-source licenses.
