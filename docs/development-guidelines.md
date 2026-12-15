# Development Guidelines — AI-Powered Expense Tracker

> **Status:** Aligned with Days 1–4 implementation (Spring Boot 4.0.10, Spring Cloud 2025.1.5, Hibernate 7.2 UTC direct JDBC binding, Nimbus JWT, exact paise allocation, and opt-in real-MySQL rollback testing).

---

## 1. Project Structure

### 1.1 Repository Layout

```
ai-expense-tracker/
├── frontend/              # React + TypeScript browser client (Vite)
├── api-gateway/           # Spring Cloud Gateway (gateway-server-webflux)
├── user-service/          # User management & Nimbus JWT issuance
├── expense-service/       # Personal expense CRUD
├── analytics-service/     # Analytics & Gemini REST API (RestClient)
├── splitting-service/     # Group expense splitting
├── alert-service/         # Budgets & alerts
├── docker/
│   └── init-db/
│       └── init.sql       # Database initialization (MySQL 8.4)
├── docs/                  # Project documentation
├── docker-compose.yml     # Full stack orchestration
├── .env.example           # Configuration template
├── .gitignore
├── AGENTS.md              # Agent instructions
└── README.md
```

The browser client is a presentation layer and runs independently from the six backend services. It must use only the public API Gateway; do not introduce direct database access or service-to-service browser calls.

### 1.2 Service Package Structure

```
com.expensetracker.{servicename}/
├── {ServiceName}Application.java
├── controller/
├── service/
├── repository/
├── entity/
├── dto/
├── mapper/
├── exception/
├── config/
├── security/
└── client/                (if calling other services or Gemini REST API)
```

---

## 2. Spring Boot 4 & Coding Conventions

### 2.1 Spring Boot 4 Starter & API Rules

- **Web starter (MVC services):** `spring-boot-starter-webmvc` (replaces `spring-boot-starter-web`).
- **Gateway starter:** `spring-cloud-starter-gateway-server-webflux` (replaces `spring-cloud-starter-gateway`).
- **Flyway starter:** `spring-boot-starter-flyway` + `flyway-mysql`.
- **Security & JWT:** `spring-boot-starter-security` + `spring-boot-starter-oauth2-resource-server`.
- **JSON (Jackson 3):** Use `tools.jackson.*` packages (`JsonMapper`), not `com.fasterxml.jackson.*`.
- **Testing:** Use `spring-boot-starter-webmvc-test` (or `spring-boot-starter-test`) and `@MockitoBean` (replaces `@MockBean`).
- **DI:** Constructor-based dependency injection. When a component declares multiple constructors (e.g. for testing convenience), explicitly annotate the production constructor with `@Autowired` so Spring does not fall back to searching for a no-arg constructor.
- **Entities ≠ DTOs:** Never expose JPA entities in API responses.

### 2.2 Controller Pattern

```java
@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {
    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @PostMapping
    public ResponseEntity<ExpenseResponse> createExpense(
            @Valid @RequestBody ExpenseRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        String userId = jwt.getSubject();
        ExpenseResponse response = expenseService.createExpense(request, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
```

**Rules:**
- No business logic in controllers.
- Always use `@Valid` on request bodies.
- Extract user identity from `@AuthenticationPrincipal Jwt` (`jwt.getSubject()`), never from client-supplied headers.

---

## 3. Security Guidelines

### 3.1 Spring Security Built-In JWT

- **Password hashing:** `BCryptPasswordEncoder` (default strength 10).
- **Token issuance (User Service only):** `NimbusJwtEncoder` with HS256 (`ImmutableSecret`) setting `sub` (user UUID), `iss`, `aud`, `iat`, and `exp` (+3600s).
- **Token validation (Protected MVC services):** `spring-boot-starter-oauth2-resource-server` with `NimbusJwtDecoder` validating signature, `exp`, `iss`, and `aud`.
- **Token validation (API Gateway):** Reactive `SecurityWebFilterChain` with `.oauth2ResourceServer(o -> o.jwt(...))` and `NimbusReactiveJwtDecoder`.
- **Clarification:** OAuth2 Resource Server is used strictly for stateless JWT validation and does not imply external OAuth login.

### 3.2 Internal API Security (`/internal/**`)

- Never routed through API Gateway.
- Dedicated `@Order(1)` `SecurityFilterChain` matching `/internal/**`.
- Validates `X-Service-Token` against `INTERNAL_SERVICE_SECRET` using `MessageDigest.isEqual` (constant-time).
- For `GET /internal/expenses/**`, also requires a valid user `Authorization: Bearer <token>` JWT so user identity is always verified cryptographically.

### 3.3 Authorization & Logging

- Resource-level ownership check (`!resource.getUserId().equals(authenticatedUserId)` → `AccessDeniedException` → `403`).
- Never log passwords, password hashes, JWT tokens, `X-Service-Token`, or `GEMINI_API_KEY`.

---

## 4. Financial Calculation Rules

### 4.1 Data Types & Input Validation

- Java: `BigDecimal` | Database: `DECIMAL(12,2)` | Currency: INR only (V1).
- Validate monetary inputs with `@Digits(integer = 10, fraction = 2)` and `@DecimalMin("0.01")`.
- Never use `double` or `float` for money.

### 4.2 Exact Integer-Paise Equal Splitting

```java
public List<BigDecimal> splitEquallyInPaise(BigDecimal totalAmount, int participantCount) {
    if (totalAmount == null || totalAmount.scale() > 2 || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
        throw new InvalidRequestException("Amount must be positive with at most 2 decimal places");
    }
    if (participantCount <= 0) {
        throw new InvalidRequestException("At least one participant is required");
    }

    long totalPaise = totalAmount.movePointRight(2).longValueExact();
    long baseSharePaise = totalPaise / participantCount;
    long remainderPaise = totalPaise % participantCount;

    List<BigDecimal> shares = new ArrayList<>(participantCount);
    for (int i = 0; i < participantCount; i++) {
        long sharePaise = baseSharePaise + (i < remainderPaise ? 1L : 0L);
        shares.add(BigDecimal.valueOf(sharePaise, 2));
    }
    return shares;
}
```

**Guarantees:**
- Zero floating-point arithmetic, zero silent rounding.
- All shares `>= 0`.
- Sum of shares equals `totalAmount` exactly.
- Deterministic allocation for identical inputs.

### 4.3 Balance Calculation

`netBalance(member) = totalPaid(member) - totalOwed(member)`
- Positive = owed money; Negative = owes money; Sum of all group balances = `0.00`.

---

## 5. Error Handling & Inter-Service Clients

### 5.1 Exception Hierarchy & Global Handler

- `ResourceNotFoundException` → `404`
- `DuplicateResourceException` / `BudgetAlreadyExistsException` → `409`
- `AccessDeniedException` → `403`
- `InvalidRequestException` → `400`
- `ServiceUnavailableException` → `503`

### 5.2 Bounded Synchronous REST Clients

- Configure `RestClient` with explicit connect/read timeouts (`2s` connect / `3s` read for internal service-to-service clients; `3s` connect / `40s` read for Gemini REST API).
- **Expense CUD → Alert Service:** Commit the expense DB transaction first, compute the committed total, then call `POST /internal/alerts/evaluate`. Catch `RestClientException` / runtime failures explicitly and log without secrets so committed expenses never fail due to Alert Service errors; missed updates reconcile during `GET /api/budgets`. Do not describe this synchronous call as asynchronous.

---

## 6. Testing & UTC Persistence Standards

- Naming: `methodName_scenario_expectedResult`
- **Java 21 Mockito Agent:** Load Mockito agent explicitly in Surefire via `<argLine>-javaagent:"${org.mockito:mockito-core:jar}"</argLine>` (enclosed in double quotes to prevent path splitting on paths with spaces).
- **Hibernate UTC Persistence:** Every database-backed service must configure both `spring.jpa.properties.hibernate.jdbc.time_zone: UTC` and `spring.jpa.properties.hibernate.type.java_time_use_direct_jdbc: true` alongside `serverTimezone=UTC` so `LocalDateTime` persists in UTC even on non-UTC JVMs.
- **Opt-In Real-MySQL Rollback Tests (`-Pmysql-rollback`):**
  - Tag real-MySQL integration tests with `@Tag("mysql-rollback")` and exclude them by default (`<surefire.excludedGroups>mysql-rollback</surefire.excludedGroups>`) so normal `.\mvnw.cmd test` stays database-free (536 unit/slice/context tests).
  - Never annotate rollback `@Test` methods with `@Transactional`; use `TransactionTemplate` + `EntityManager.flush()` + intentional unchecked exception + independent post-transaction SQL/JDBC 4.2 assertions (`DATE_FORMAT` and `ResultSet.getObject(..., LocalDateTime.class)`), paired with commit-control tests and exact-ID cleanup.
  - Enforce pre-DataSource/pre-Flyway `ApplicationContextInitializer` guards and runtime `SELECT DATABASE()` checks pinning tests strictly to the ephemeral `127.0.0.1:3308` `--tmpfs` test schemas (`expenses_rollback_test`, `splitting_rollback_test`, `alerts_rollback_test`).
- Critical unit test coverage:
  - Integer-paise equal splitting (including non-divisible amounts like `100.00 / 3`, `0.05 / 3`, `1000.00 / 7`)
  - Group balance calculation & zero-sum invariant
  - Budget threshold evaluation (50%, 80%, 100%, idempotency, stale `evaluatedAt` rejection)
  - Nimbus JWT generation & validation (valid, expired, wrong issuer/audience, invalid signature)
  - Resource-level authorization & internal endpoint `X-Service-Token` enforcement
  - Gemini `RestClient` error handling (429 quota, timeout, malformed JSON)

---

## 7. Git, Docker & Flyway Standards

- Branch per day (`day-1/foundation`, etc.); conventional commits (`feat(scope): ...`).
- Multi-stage Dockerfiles: `maven:3.9.9-eclipse-temurin-21-alpine` → `eclipse-temurin:21-jre-alpine`.
- Actuator `/actuator/health` enabled for Docker health checks.
- Flyway migrations in `src/main/resources/db/migration/V{n}__{desc}.sql` with `spring.jpa.hibernate.ddl-auto=validate`.

## 8. Frontend Client

- Use TypeScript and keep API request construction and error handling in `frontend/src/api.ts`.
- Send requests to relative `/api/**` paths. The Vite development server proxies them to `http://127.0.0.1:8080` by default; `VITE_API_PROXY_TARGET` may override that local target.
- Store the JWT only in `sessionStorage` and attach it as `Authorization: Bearer <token>` for protected public endpoints.
- Never call `/internal/**`, downstream service ports, or a database from browser code. Do not log or persist the JWT.
