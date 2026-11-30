# AI-Powered Expense Tracker

> **Status:** Days 1, 2, and 3 complete (User Service, Expense Service, Analytics Service, API Gateway, Gemini AI Integration). Splitting Service and Alert Service scheduled for Day 4. See the [Milestone Tracker](docs/milestone-tracker.md) for detailed verification evidence.

A backend-focused personal finance management platform built with Java microservices. Features personal expense tracking, deterministic financial analytics, AI-powered spending insights via Google Gemini, and planned group expense splitting (Splitwise-style) and budget alerts.

## System Architecture

```
┌─────────────────────────────────────────────────────┐
│                   Client (Postman)                  │
└──────────────────────┬──────────────────────────────┘
                       │ :8080 (Published to host)
              ┌────────▼────────┐
              │   API Gateway   │
              │ (Spring Cloud)  │
              └───┬──┬──┬──┬──┬─┘
        ┌─────────┘  │  │  │  └─────────┐
        ▼            ▼  │  ▼            ▼
  ┌──────────┐ ┌──────┐ │ ┌────────┐ ┌───────┐
  │  User    │ │Expense│ │ │Splitting│ │ Alert │
  │ Service  │ │Service│ │ │Service │ │Service│
  │  :8081   │ │ :8082 │ │ │ :8084  │ │ :8085 │
  │ (Active) │ │(Active│ │ │(Day 4) │ │(Day 4)│
  └────┬─────┘ └───┬──┘ │ └───┬────┘ └───┬───┘
       │           │     │     │          │
       ▼           ▼     │     ▼          ▼
  ┌─────────┐ ┌────────┐ │ ┌────────┐ ┌────────┐
  │users_db │ │expenses│ │ │splitting│ │alerts  │
  │         │ │  _db   │ │ │  _db   │ │  _db   │
  └─────────┘ └────────┘ │ └────────┘ └────────┘
                         │
                ┌────────▼────────┐
                │   Analytics     │
                │   Service       │
                │    :8083        │
                │   (Active)      │
                └────────┬────────┘
                    ┌────┴────┐
                    ▼         ▼
              ┌──────────┐ ┌──────────┐
              │analytics │ │ Google   │
              │   _db    │ │  Gemini  │
              │          │ │ REST API │
              └──────────┘ └──────────┘
```

## Technology Stack

| Technology | Version / Specification | Purpose |
|---|---|---|
| Java | 21 LTS (Eclipse Temurin) | Language runtime |
| Spring Boot | 4.0.10 | Modular starters, Jakarta EE 11, Jackson 3 |
| Spring Cloud | 2025.1.5 (Oakwood) | Microservices BOM & Gateway (`gateway-server-webflux`) |
| Spring Security | Built-in OAuth2 Resource Server | Centralized JWT validation (`NimbusJwtEncoder`/`Decoder`, HS256) |
| Spring Data JPA / Hibernate | 7.x (Hibernate ORM core) | Relational persistence & schema validation (`ddl-auto=validate`) |
| MySQL | 8.4 LTS (Engine: 8.4.13) | Relational database (5 logically isolated databases) |
| Google Gemini REST API | `gemini-3.5-flash-lite` | Direct REST structured insight generation (`RestClient`) |
| Flyway | Managed by Spring Boot | Database schema migrations (`V1__...sql`) |
| Docker & Docker Compose | Docker Compose v2 | Multi-container local orchestration |
| Springdoc OpenAPI | 3.0.3 | Centralized Swagger UI (`webflux-ui` & `webmvc-ui`) |
| Testing | JUnit 5, Mockito | 292 passing automated unit and integration tests |
| Build Tool | Maven 3.9.9 | Maven Wrapper (`mvnw`) per service |

## Implemented Features

### Day 1: Infrastructure, User Service & API Gateway
- [x] Monorepo layout with independent Maven service builds
- [x] Single MySQL 8.4 instance with 5 logically isolated databases & dedicated credentials
- [x] User registration (`POST /api/auth/register`) with BCrypt password hashing
- [x] User login (`POST /api/auth/login`) with Nimbus HS256 JWT access token issuance
- [x] User profile retrieval (`GET /api/users/me`) with token subject resolution
- [x] API Gateway routing with reactive JWT validation filter & internal header sanitization
- [x] Centralized Gateway Swagger UI (`/swagger-ui.html`) aggregating service OpenAPI specs

### Day 2: Personal Expense Management
- [x] Personal expense CRUD endpoints (`POST`, `GET`, `PUT`, `DELETE /api/expenses/**`)
- [x] Category and date range filtering with pagination (`GET /api/expenses`)
- [x] Strict resource-level authorization (users can only access their own expenses)
- [x] Monetary validation with `BigDecimal` and `@Digits(integer=10, fraction=2)`
- [x] Internal authenticated endpoints (`/internal/expenses/**`) protected by `X-Service-Token`
- [x] Flyway migrations and schema validation for `expenses_db`

### Day 3: Financial Analytics & Gemini AI Insights
- [x] Synchronous internal REST client (`ExpenseServiceClient`) communicating with Expense Service
- [x] Deterministic monthly summary calculation (`GET /api/analytics/summary`)
- [x] Category spending breakdown and percentage calculations (`GET /api/analytics/categories`)
- [x] Top spending categories ranking (`GET /api/analytics/top-categories`)
- [x] Multi-month trend analysis (`GET /api/analytics/monthly`) with dedicated 70s Gateway timeout
- [x] Direct Gemini REST API client (`GeminiClient`) using Spring `RestClient` and `gemini-3.5-flash-lite`
- [x] Structured AI insight generation (`POST /api/analytics/insights`) with 60s Gateway timeout
- [x] Actionable recommendations (1-5 bullet points) and narrative insight text
- [x] MySQL JSON persistence (`recommendations` as native JSON array, `summary_data` as native JSON object)
- [x] Paginated AI insight history retrieval (`GET /api/analytics/insights`)
- [x] Immutable historical financial snapshots decoupled from subsequent expense modifications
- [x] Graceful degradation: deterministic analytics and saved history remain 100% available during Gemini outages
- [x] Downstream resilience: sanitized HTTP 503 handling during Expense Service outages

### Day 4: Planned Features (Pending)
- [ ] Group expense creation and exact integer-paise equal splitting (`splitting-service`)
- [ ] Balance calculation and settlement recommendations
- [ ] Budget management and threshold alerts (`alert-service`)
- [ ] Monotonic alert triggering and post-commit expense-to-alert evaluation

## Microservices Inventory

| Service | Internal Port | Published Port | Database | Status | Description |
|---|---:|---:|---|---|---|
| API Gateway | 8080 | 127.0.0.1:8080 | — | Active | Single client entry point, reactive JWT verification, route forwarding & timeouts |
| User Service | 8081 | None (Internal) | `users_db` | Active | User registration, authentication, JWT issuance, profile management |
| Expense Service | 8082 | None (Internal) | `expenses_db` | Active | Personal expense CRUD, category/monthly filtering, internal queries |
| Analytics Service | 8083 | None (Internal) | `analytics_db` | Active | Deterministic financial analytics, category breakdowns, Gemini AI insights |
| Splitting Service | 8084 | None (Internal) | `splitting_db` | Day 4 | Group expenses, exact paise splitting, balances, settlements |
| Alert Service | 8085 | None (Internal) | `alerts_db` | Day 4 | Monthly category budgets, threshold evaluations, alerts |
| MySQL | 3306 | None (Internal) | All 5 DBs | Active | Dedicated MySQL 8.4 LTS instance with credential privilege isolation |

## Prerequisites

- **Java 21 LTS** (Eclipse Temurin recommended)
- **Docker Desktop** (with Docker Compose v2)
- **Maven 3.9+** (or use included `./mvnw` wrappers)
- **Google Gemini API Key** (optional; required only for generating new AI insights via `POST /api/analytics/insights`)

## Local Quick Start

### 1. Clone the Repository
```bash
git clone https://github.com/your-username/ai-expense-tracker.git
cd ai-expense-tracker
```

### 2. Configure Environment Variables
Copy `.env.example` to `.env` and configure your local values:
```bash
cp .env.example .env
```
Key configuration parameters:
```env
# MySQL Root & Service Passwords
MYSQL_ROOT_PASSWORD=your_secure_root_password
USER_DB_PASSWORD=your_user_db_password
EXPENSE_DB_PASSWORD=your_expense_db_password
ANALYTICS_DB_PASSWORD=your_analytics_db_password
SPLITTING_DB_PASSWORD=your_splitting_db_password
ALERT_DB_PASSWORD=your_alert_db_password

# JWT Shared Secret (Base64-encoded 256-bit or longer key)
JWT_SECRET=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=
JWT_ISSUER=ai-expense-tracker
JWT_AUDIENCE=ai-expense-tracker-api
JWT_EXPIRATION_SECONDS=3600

# Internal Service-to-Service Secret
INTERNAL_SERVICE_SECRET=your_internal_service_secret

# Google Gemini API (Configured with safe defaults)
GEMINI_API_KEY=your_actual_gemini_api_key_here
GEMINI_MODEL=gemini-3.5-flash-lite
GEMINI_CONNECT_TIMEOUT=3s
GEMINI_READ_TIMEOUT=40s
```

> **Note on AI Insights:** Deterministic analytics (`/summary`, `/categories`, `/monthly`) and previously saved insight history do **not** require a valid Gemini API key. If `GEMINI_API_KEY` is omitted or invalid, the Analytics Service will still start cleanly, and `POST /api/analytics/insights` will return a sanitized `HTTP 503 Service Unavailable`.

### 3. Build and Start the Application
```bash
docker compose up --build -d
```
Verify container health:
```bash
docker compose ps
```
All five containers (`expense-tracker-mysql`, `expense-tracker-user-service`, `expense-tracker-expense-service`, `expense-tracker-analytics-service`, `expense-tracker-api-gateway`) should report `Up (healthy)`.

### 4. Access the API
- **API Gateway Base URL:** `http://localhost:8080`
- **Swagger UI (Interactive API Docs):** `http://localhost:8080/swagger-ui.html`
- **Analytics OpenAPI Docs:** `http://localhost:8080/v3/api-docs/analytics-service`
- **Expense OpenAPI Docs:** `http://localhost:8080/v3/api-docs/expense-service`
- **User OpenAPI Docs:** `http://localhost:8080/v3/api-docs/user-service`

## Project Documentation

| Document | Description |
|---|---|
| [Project Blueprint](docs/project-blueprint.md) | Complete system architecture, workflows, communication patterns, and boundaries |
| [Technical Decisions](docs/technical-decisions.md) | Architectural trade-offs, technology versions, and design rationales |
| [Database Design](docs/database-design.md) | Database schemas, column specifications, constraints, and Flyway migrations |
| [API Contracts](docs/api-contracts.md) | Comprehensive REST endpoint definitions, request/response DTOs, and error codes |
| [Development Guidelines](docs/development-guidelines.md) | Coding conventions, security guidelines, and test execution standards |
| [Milestone Tracker](docs/milestone-tracker.md) | Day-by-day implementation progress, acceptance criteria, and verification logs |
| [Agent Guidelines](AGENTS.md) | Instructions and architectural rules for coding agents |

## Scope & Non-Goals

This repository is an architectural demonstration of a backend microservices system. In accordance with project requirements:
- **No Frontend:** Built strictly as a headless REST API platform.
- **No Payment Processing:** Does not integrate with banks, payment gateways, or real money transfers.
- **No Cloud Deployment / Kubernetes:** Local multi-container Docker Compose deployment only.
- **Synchronous REST Communication:** Avoids messaging queues (Kafka, RabbitMQ) and service discovery engines (Eureka) in favor of bounded HTTP REST client calls.

## License

This project is developed for educational and portfolio demonstration purposes. Third-party dependencies are licensed under their respective open-source licenses.
