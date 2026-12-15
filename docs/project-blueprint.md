# Project Blueprint — AI-Powered Expense Tracker

> **Status:** Backend Days 1–5 implementation, testing, and documentation are complete across all six services (**544 passing automated tests**: 536 final default regression tests + 8 previously verified real-MySQL integration tests; 7 healthy Docker containers; live ledger isolation; **16/16** Swagger UI checks; Postman collection statically validated). A React + TypeScript browser client now lives in `frontend/`; its build and API workflow are documented in the [Milestone Tracker](milestone-tracker.md). Final commit and GitHub push remain pending owner action.

---

## 1. System Overview

### 1.1 Objective

A backend personal finance management platform enabling:

- Personal expense tracking with category and date filtering.
- Monthly and category-wise spending analytics.
- AI-generated financial insights via Google Gemini REST API.
- Group expense creation and exact equal splitting (Splitwise-style).
- Outstanding balance calculation and settlement suggestions.
- Monthly budget management with threshold alerts.

### 1.2 Non-Goals (Version 1)

- Kafka, RabbitMQ, Redis, Kubernetes, Eureka
- Payment gateways or bank integration
- OCR receipt scanning or file uploads
- Multi-currency support
- Actual settlement payment processing
- Custom/unequal expense splitting
- Email/SMS notifications
- Admin dashboards
- Cloud deployment
- Advanced AI agents
- External OAuth login, MFA, complex role management, refresh tokens

---

## 2. Architecture

### 2.1 Architecture Diagram

```mermaid
graph TB
    Client["Browser Web Client / Swagger UI / Postman"]

    subgraph Gateway["API Gateway :8080"]
        GW["Spring Cloud Gateway WebFlux<br/>Reactive JWT Validation + Routing"]
    end

    subgraph Services["Microservices"]
        US["User Service :8081"]
        ES["Expense Service :8082"]
        AS["Analytics Service :8083"]
        SS["Splitting Service :8084"]
        ALS["Alert Service :8085"]
    end

    subgraph DB["MySQL 8.4 Instance :3306"]
        UDB["users_db"]
        EDB["expenses_db"]
        ADB["analytics_db"]
        SDB["splitting_db"]
        ALDB["alerts_db"]
    end

    GEMINI["Google Gemini REST API"]

    Client -->|":8080"| GW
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

    AS -->|"REST: fetch expenses"| ES
    ES -->|"REST (post-commit): push totals"| ALS
    ALS -->|"REST (budget CUD/reconcile): fetch total"| ES
    SS -->|"REST: validate users"| US
    AS -->|"REST (RestClient): AI insights"| GEMINI
```

### 2.2 Service Inventory

| Service | Port | Database | Responsibility |
|---|---:|---|---|
| API Gateway | 8080 | None | Client entry point, reactive JWT validation, request routing |
| User Service | 8081 | users_db | Registration, login, JWT issuance, profiles |
| Expense Service | 8082 | expenses_db | Personal expense CRUD, filtering |
| Analytics Service | 8083 | analytics_db | Spending analytics, AI insights |
| Splitting Service | 8084 | splitting_db | Groups, shared expenses, balances, settlements |
| Alert Service | 8085 | alerts_db | Budgets, threshold alerts |
| Browser Web Client | Vite dev server :5173 | None | Responsive UI for the public Gateway APIs |

### 2.3 Communication Patterns

All inter-service communication is **synchronous REST over HTTP** with bounded timeouts.

| Caller | Callee | Purpose | Failure Impact |
|---|---|---|---|
| Analytics Service | Expense Service | Fetch user expenses for analysis | Analytics endpoints return 503 |
| Expense Service | Alert Service | Push committed category/month total after expense CUD | Expense succeeds; alert may be delayed until next change or reconciliation |
| Alert Service | Expense Service | Fetch category/month total on budget CUD or reconciliation | Budget CRUD still succeeds; reconciliation deferred |
| Splitting Service | User Service | Validate that added members exist | Member addition rejected |

> **Bidirectional Dependency Note:** `Expense Service ↔ Alert Service` is a bidirectional runtime dependency, but it is **strictly decoupled per workflow** to avoid circular request chains:
> - During **expense CUD**, Expense Service commits its transaction first, computes the committed total, and pushes it to Alert Service (`POST /internal/alerts/evaluate`). Alert Service does **not** call back into Expense Service.
> - During **budget CUD or reconciliation**, Alert Service fetches the current total from Expense Service (`GET /internal/expenses/category-total`). Expense Service does **not** call back into Alert Service.

### 2.4 Key Design Decisions

1. **Single MySQL 8.4 instance, five databases**: Simpler infrastructure while maintaining logical isolation.
2. **Spring Security built-in JWT (`NimbusJwtEncoder`/`Decoder`, OAuth2 Resource Server)**: Standard, zero custom crypto parsing. Shared HS256 secret trade-off documented.
3. **No shared libraries**: Each service is independently buildable.
4. **Personal and shared expenses are separate ledgers**: Shared expenses in splitting-service do not appear in expense-service or analytics.

### 2.5 Browser Client

The `frontend/` directory contains the browser-facing React + TypeScript application. It runs separately from Docker Compose during local development (`http://127.0.0.1:5173`) and proxies `/api/**` requests to the API Gateway (`http://127.0.0.1:8080`). The client provides account access, personal expense tracking, analytics and AI insights, budgets and alerts, shared groups, and profile settings. It is not a seventh backend service, does not connect to databases, and never calls internal endpoints or downstream service ports directly.

---

## 3. Service Responsibilities

### 3.1 User Service

- User registration with email uniqueness validation
- `BCryptPasswordEncoder` password hashing
- JWT issuance via `NimbusJwtEncoder` (subject = user UUID, issuer, audience, 1-hour expiry)
- Profile retrieval and update
- Public user info lookup (no password hash exposure)

### 3.2 Expense Service

- Personal expense CRUD (create, read, update, delete)
- Category-based filtering (9 predefined categories)
- Monthly filtering
- Ownership-based authorization (JWT subject = owner)
- Provides expense data to Analytics Service and category totals to Alert Service (`/internal/expenses/category-total`)
- After committing expense CUD transactions, sends a bounded synchronous REST request to Alert Service (`POST /internal/alerts/evaluate`) with the committed total; catches failures explicitly so committed expenses never fail due to Alert Service unavailability

### 3.3 Analytics Service

- Retrieves user expense data from Expense Service via REST
- Calculates: monthly totals, category-wise breakdown, top categories, average daily spending, month-over-month comparison
- All calculations are deterministic (Java/DB, not AI)
- Generates AI insights via direct Gemini REST API using Spring `RestClient` (sends aggregated summaries, not raw data)
- Persists generated insights with timestamps in `analytics_db`
- Graceful degradation when Gemini is unavailable

### 3.4 Splitting Service

- Group creation and member management (creator auto-added)
- Shared expense recording with deterministic integer-paise equal splitting
- Balance calculation (positive = owed money, negative = owes money, zero-sum)
- Settlement suggestion generation (simplified debt optimization)
- Authorization: only group members can access group data; only creator can add members (V1)
- Validates member existence via User Service REST call

### 3.5 Alert Service

- Monthly category-based budget CRUD
- Budget uniqueness: one budget per `(user, category, month)`
- Threshold evaluation at 50%, 80%, 100% of budget
- Idempotent, monotonic threshold alerts with stale-timestamp protection (`last_evaluated_at`)
- Duplicate alert prevention per `(budget, threshold)`
- On-demand reconciliation during budget retrieval/updates
- Alert history retrieval and read marking

---

## 4. Security Architecture

### 4.1 Authentication Flow

```mermaid
sequenceDiagram
    participant C as Client
    participant GW as API Gateway
    participant US as User Service
    participant SVC as Protected Service

    C->>GW: POST /api/auth/login
    GW->>US: Forward login request
    US->>US: Validate credentials (BCryptPasswordEncoder)
    US->>US: Issue JWT via NimbusJwtEncoder (sub=userId, iss, aud, exp=1h)
    US-->>GW: JWT token
    GW-->>C: JWT token

    C->>GW: GET /api/expenses (Bearer token)
    GW->>GW: Reactive JWT validation (NimbusJwtDecoder: sig, exp, iss, aud)
    GW->>SVC: Forward request + Authorization: Bearer token
    SVC->>SVC: OAuth2 Resource Server JWT validation + extract sub (userId)
    SVC-->>GW: Response
    GW-->>C: Response
```

### 4.2 Security Model

- **Authentication**: Stateless JWT (HS256) using Spring Security's `NimbusJwtEncoder` / `NimbusJwtDecoder` and OAuth2 Resource Server (does **not** imply external OAuth login)
- **Token issuer**: Only User Service issues user access tokens
- **Token lifetime**: 1 hour (`3600` seconds)
- **Claims validated**: Signature, expiration, issuer (`iss`), audience (`aud`), subject (`sub` = user UUID)
- **Authorization**: Resource-level ownership checks in every service
- **Internal API security**: `/internal/**` routes are excluded from Gateway routing and enforce explicit service credential authentication (`X-Service-Token`) plus verified user JWT where user-scoped data is accessed
- **Secrets management**: Environment variables only, never committed

---

## 5. Infrastructure

### 5.1 Docker Compose Stack

Seven containers:
1. `mysql` — Single MySQL 8.4 LTS instance with five databases
2. `api-gateway` — Spring Cloud Gateway (`gateway-server-webflux`)
3. `user-service` — User management
4. `expense-service` — Expense CRUD
5. `analytics-service` — Analytics and AI
6. `splitting-service` — Group splitting
7. `alert-service` — Budgets and alerts

### 5.2 Networking & Persistence

- Docker bridge network for inter-service communication using Docker service names
- Only port 8080 (Gateway) exposed to host by default (MySQL 3306 optionally exposed for dev)
- Named Docker volume for MySQL data persistence
- Flyway migrations (`spring-boot-starter-flyway` + `flyway-mysql`) for schema management
- Database initialization script creates databases, users (`caching_sha2_password`), and grants

---

## 6. Definition of Done (Version 1)

- [x] All six backend applications build and start in Docker Compose (`Day 5A` rebuilt 7 healthy containers)
- [x] User registration, login, and Nimbus JWT authentication work end-to-end
- [x] Personal expense CRUD with filtering is functional
- [x] Analytics endpoints return calculated metrics
- [x] Gemini AI insights work via direct REST integration (with graceful fallback)
- [x] Group creation, member management, and exact integer-paise equal splitting work
- [x] Balance calculation and settlement suggestions are correct
- [x] Budget CRUD, threshold alerts, and reconciliation function correctly
- [x] Internal endpoints are blocked at Gateway and protected by service auth
- [x] Full Day 5 E2E verification on rebuilt images & **16/16** interactive Swagger UI checks passed
- [x] Postman collection (`postman/ai-expense-tracker.postman_collection.json`, 32 public ops) generated and statically validated; final 536-test default regression (`544` cumulative) and security audit passed
- [ ] Final manual commit & GitHub push by project owner
- [x] Unit tests and isolated real-MySQL rollback tests cover critical business logic (**544 passing tests**)
- [x] README with setup instructions
- [ ] Browser client authentication and data workflows verified end-to-end against a running API Gateway
- [x] No secrets committed to repository
