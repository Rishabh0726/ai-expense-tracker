# AGENTS.md — AI Expense Tracker

## Purpose

Permanent instructions for every future coding agent working on this repository.
Read this file completely before making any code changes.

---

## 1. Required Reference Documents

Before implementing any feature, read and understand these documents:

| Document | Path | Purpose |
|---|---|---|
| Project Blueprint | `docs/project-blueprint.md` | Architecture, services, workflows, exclusions |
| Technical Decisions | `docs/technical-decisions.md` | Technology choices, versions, compatibility |
| Database Design | `docs/database-design.md` | Schemas, data types, constraints, ownership |
| API Contracts | `docs/api-contracts.md` | Endpoints, request/response formats, status codes |
| Development Guidelines | `docs/development-guidelines.md` | Coding conventions, security, testing, Git |
| Milestone Tracker | `docs/milestone-tracker.md` | Day-by-day roadmap, acceptance criteria, status |

---

## 2. Architecture Rules

- **Six backend applications**: api-gateway (8080), user-service (8081), expense-service (8082), analytics-service (8083), splitting-service (8084), alert-service (8085).
- **Browser frontend**: `frontend/` is the React + TypeScript client; it is not a backend microservice and all requests go through the API Gateway.
- **One MySQL instance**, five logically isolated databases with separate credentials.
- **No cross-database queries.** Services communicate via synchronous REST only.
- **No service discovery, Kafka, RabbitMQ, Redis, or Kubernetes.**
- **Monorepo** with independent Maven projects per service.
- **Spring Cloud Gateway** (`spring-cloud-starter-gateway-server-webflux`) as the single client entry point.

---

## 3. Technology Stack (Locked Versions)

| Technology | Version | Notes |
|---|---|---|
| Java | 21 LTS | Temurin distribution; approved upgrade from Java 17 baseline |
| Spring Boot | 4.0.10 | Parent POM (modular starters, Jakarta EE 11, Jackson 3) |
| Spring Cloud | 2025.1.5 (Oakwood) | BOM import |
| Spring Cloud Gateway | Managed by Spring Cloud BOM | `spring-cloud-starter-gateway-server-webflux` |
| Springdoc OpenAPI | 3.0.x (3.0.3) | `webmvc-ui` for services, `webflux-ui` for gateway |
| MySQL | 8.4 LTS | Docker image (`mysql:8.4`) + `com.mysql:mysql-connector-j` |
| JWT / Security | Spring Security built-in | `NimbusJwtEncoder`, `NimbusJwtDecoder`, OAuth2 Resource Server |
| Flyway | Managed by Spring Boot | `spring-boot-starter-flyway` + `flyway-mysql` |
| Gemini API | Direct REST (`RestClient`) | Default model: `gemini-3.5-flash-lite` (configurable; runtime upgrade from `gemini-3.8-flash` per Google recommendation) |
| Maven | 3.9.9 | Via Maven Wrapper (`mvnw`) |
| Web client | React 19, TypeScript 5.7, Vite 6 | `frontend/`; versions are pinned by `frontend/package-lock.json` |

Do not upgrade or change versions without updating `docs/technical-decisions.md`.

---

## 4. Development Rules

### 4.1 Code Structure

Every service follows this package layout:
```
com.expensetracker.{servicename}/
├── controller/
├── service/
├── repository/
├── entity/
├── dto/
├── mapper/
├── exception/
├── config/
├── security/
└── client/        (only if service calls other services)
```

### 4.2 Mandatory Conventions

- **Constructor-based dependency injection** only. No `@Autowired` on fields.
- **Entities ≠ DTOs.** Never expose JPA entities directly in API responses.
- **BigDecimal** for all monetary values. Never `double` or `float`.
- **UUID** as primary key type (`CHAR(36)` in MySQL).
- **Enum values stored as strings** (`@Enumerated(EnumType.STRING)`).
- **Jakarta Bean Validation** on all request DTOs.
- **Centralized exception handling** via `@RestControllerAdvice`.
- **Transactions** (`@Transactional`) for multi-write operations.
- **Logging**: SLF4J. Never log passwords, tokens, API keys, or PII.
- **Date/time**: `LocalDate` for dates, `LocalDateTime` for timestamps, stored as UTC.
- **Frontend**: TypeScript in `frontend/`; route all public API calls through `frontend/src/api.ts` and the API Gateway. Keep the JWT in `sessionStorage`, never persist it in local storage, and never call `/internal/**` or a service port directly.

### 4.3 Security Rules

- JWT subject = authenticated user ID (UUID string).
- Use Spring Security's built-in JWT infrastructure (`NimbusJwtEncoder`, `NimbusJwtDecoder`, OAuth2 Resource Server).
- Only User Service issues user access tokens.
- Validate JWT signature, expiration, issuer, and audience at both Gateway and service level.
- Extract user identity from validated JWT only. Never trust client headers for identity.
- BCrypt (`BCryptPasswordEncoder`) for password hashing. Never store plaintext passwords.
- Resource-level authorization: users can only access their own data.
- Internal endpoints (`/internal/**`) must NEVER be exposed through the API Gateway and must enforce explicit service authentication.
- Never disable Spring Security to fix integration issues.
- Never commit secrets, API keys, or real passwords. Use environment variables.
- Forward `Authorization: Bearer <token>` header for user-authorized inter-service calls.
- The browser client sends the JWT only as a Bearer token to public Gateway routes; it must not read identity from client-controlled headers.

### 4.4 Financial Rules

- Currency: INR only (Version 1).
- Monetary input validation: at most 2 decimal places (`DECIMAL(12,2)`).
- Equal expense splitting: convert total to integer paise (`long`), compute integer quotient and remainder, and distribute 1 paisa each to the first `remainder` participants before converting back to `BigDecimal`.
- All split amounts must sum exactly to the total expense (zero floating-point arithmetic).
- All member net balances in a group must sum to zero.

### 4.5 Testing Standards

- **Unit tests**: JUnit 5 + Mockito (`@MockitoBean` in Spring Boot 4 tests) for service-layer business logic.
- **Integration tests**: `@SpringBootTest` for critical flows.
- **Test naming**: `methodName_scenario_expectedResult`.
- **Minimum coverage**: Core business logic (integer-paise splitting math, balance calculation, budget thresholds).
- Write tests during implementation, not at the end.

### 4.6 Git Workflow

- Branch from `main` for each day/feature.
- Commit messages: `type(scope): description` (e.g., `feat(expense): add CRUD endpoints`).
- Never commit `.env`, `target/`, IDE files, or secrets.
- Verify `.gitignore` coverage before committing.

---

## 5. Milestone Boundaries

| Day | Scope | Prerequisite |
|---|---|---|
| 1 | Infrastructure, User Service, Gateway | Phase 0 & 0.1 complete |
| 2 | Expense Service | Day 1 complete |
| 3 | Analytics Service, Gemini AI | Day 2 complete |
| 4 | Splitting Service, Alert Service | Day 3 complete |
| 5 | Integration, Testing, Documentation, Delivery | Day 4 complete |

**Do not implement Day N+1 features during Day N.**

---

## 6. Verification Requirements

Before declaring any milestone complete:

1. All new endpoints respond with correct status codes.
2. Authentication is enforced on protected endpoints and internal endpoints.
3. Resource-level authorization prevents cross-user access.
4. Unit tests pass for new business logic.
5. Docker Compose starts all implemented services without errors.
6. No secrets are present in committed files.
7. `docs/milestone-tracker.md` is updated with evidence.

---

## 7. What NOT to Do

- Do not add Kafka, RabbitMQ, Redis, Eureka, or Kubernetes.
- Do not implement payment processing or bank integration.
- Do not introduce shared libraries that couple services.
- Do not use `double`/`float` for money.
- Do not silently change architecture decisions.
- Do not mark features as complete without testing evidence.
- Do not expand scope beyond the approved specification.
