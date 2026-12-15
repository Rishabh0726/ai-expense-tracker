# Technical Decisions — AI-Powered Expense Tracker

> **Status:** Days 1–4 implemented and verified (including Day 4D real-MySQL rollback tests and UTC persistence alignment). All versions and architectural decisions verified against official documentation and runtime execution.

---

## 1. Java Version

### Decision: Java 21 LTS (Temurin)

| Factor | Java 17 | Java 21 |
|---|---|---|
| LTS Support | Until Sept 2027 | Until Sept 2031 |
| Spring Boot 4.0.x | Supported (minimum) | Supported (recommended) |
| Virtual Threads / Pattern Matching / Records | Partial | Full stable support |
| Developer's local JDK | Not installed | 21.0.12.1 (Temurin) installed |

**Justification:** Java 21 is locally installed, is fully supported by Spring Boot 4.0.10, and has longer LTS support.

**Reference:** [Spring Boot 4.0 System Requirements](https://docs.spring.io/spring-boot/4.0/system-requirements.html)

---

## 2. Spring Boot Version & Boot 4 Architectural Changes

### Decision: Spring Boot 4.0.10

| Criteria | Decision |
|---|---|
| Version | `4.0.10` |
| Java compatibility | 17–25 (using Java 21 LTS) |
| Spring Framework | 7.0.x |
| Jakarta EE | Jakarta EE 11 (`jakarta.*` namespace) |
| Default JSON library | Jackson 3 (`tools.jackson.*`) |

**Spring Boot 4 Changes Accounted For:**
1. **Modularized Starters:** `spring-boot-starter-web` is replaced by `spring-boot-starter-webmvc` (and `spring-boot-starter-webmvc-test` for MVC slice tests). Flyway uses the dedicated `spring-boot-starter-flyway` starter.
2. **Jackson 3 (`tools.jackson.*`):** Spring Boot 4 defaults to Jackson 3 (`JsonMapper` / `tools.jackson.databind.*`) instead of Jackson 2 (`com.fasterxml.jackson.*`). DTOs and custom serialization must target Jackson 3 annotations/APIs.
3. **Testing:** Use JUnit 5 and Spring Framework 7's `@MockitoBean` (replacing `@MockBean`).
4. **Spring Security 7:** Built-in OAuth2 Resource Server and Nimbus JWT support align natively with Spring Boot 4.

**Reference:** [Spring Boot 4.0 Release Notes & Blog](https://spring.io/projects/spring-boot)

---

## 3. Spring Cloud Release Train & Gateway

### Decision: Spring Cloud 2025.1.5 (Oakwood)

| Criteria | Decision |
|---|---|
| Release train | `2025.1.5` (Oakwood) |
| Spring Boot compatibility | `4.0.x` (specifically aligned with `4.0.10`) |
| Gateway starter | `org.springframework.cloud:spring-cloud-starter-gateway-server-webflux` |

**Important Spring Cloud 2025.1 Artifact & Config Change:**
In Spring Cloud 2025.1, the legacy `spring-cloud-starter-gateway` artifact was replaced by `spring-cloud-starter-gateway-server-webflux` (reactive Netty-based) and `spring-cloud-starter-gateway-server-webmvc`. We use `spring-cloud-starter-gateway-server-webflux`, whose YAML configuration prefix is `spring.cloud.gateway.server.webflux` (routes and `httpclient` timeouts).

**Maven BOM:**
```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.springframework.cloud</groupId>
            <artifactId>spring-cloud-dependencies</artifactId>
            <version>2025.1.5</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

**References:**
- [Spring Cloud 2025.1.5 Release Announcement](https://spring.io/blog/2026/11/20/spring-cloud-2025-1-5-has-been-released/)
- [Spring Cloud 2025.1 Reference Documentation](https://docs.spring.io/spring-cloud-release/reference/2025.1/index.html)

---

## 4. Springdoc OpenAPI

### Decision: Springdoc OpenAPI 3.0.x (`3.0.3`)

| Component | Artifact |
|---|---|
| Business services (MVC) | `org.springdoc:springdoc-openapi-starter-webmvc-ui:3.0.3` |
| API Gateway (WebFlux) | `org.springdoc:springdoc-openapi-starter-webflux-ui:3.0.3` |

**Key point:** Springdoc `3.0.x` is built specifically for Spring Boot 4.0.x (Spring Framework 7 + Jackson 3). Springdoc v2.x targets Spring Boot 3.x and is incompatible.

**Reference:** [Springdoc OpenAPI Documentation](https://springdoc.org/)

---

## 5. MySQL 8.4 LTS

### Decision: MySQL 8.4 LTS (Docker image: `mysql:8.4`, Engine: 8.4.13)

| Criteria | Decision |
|---|---|
| Docker image | `mysql:8.4` (pulls stable MySQL 8.4 LTS maintenance series; currently 8.4.13) |
| Actual running engine | MySQL 8.4.13 LTS |
| JDBC driver | `com.mysql:mysql-connector-j` (BOM-managed, 8.4+) |
| Driver class | `com.mysql.cj.jdbc.Driver` |
| Auth plugin | `caching_sha2_password` (default in 8.4; `mysql_native_password` disabled) |
| Character set | `utf8mb4` / `utf8mb4_unicode_ci` |

**Compatibility & Patch Note:** MySQL 8.4 LTS disables `mysql_native_password` by default. Database init scripts create users compatible with `caching_sha2_password`, and `mysql-connector-j` 8.4+ (managed by Spring Boot 4 BOM) supports it natively. The Docker image tag `mysql:8.4` represents a floating minor-version tag that resolved to patch release 8.4.13 in our runtime environment. In accordance with architecture guidelines, the image tag is kept at `mysql:8.4` without artificial database recreation.

**Reference:** [MySQL 8.4 Reference Manual](https://dev.mysql.com/doc/refman/8.4/en/)

---

## 6. JWT & Spring Security Implementation

### Decision: Spring Security Built-In JWT (`NimbusJwtEncoder`, `NimbusJwtDecoder`, OAuth2 Resource Server)

Instead of adding third-party `io.jsonwebtoken` (JJWT) dependencies and custom JWT parsing filters, we use Spring Security's built-in JWT infrastructure (`spring-boot-starter-oauth2-resource-server` + `spring-boot-starter-security`):

| Component | Implementation |
|---|---|
| Password hashing | `BCryptPasswordEncoder` |
| Token generation (User Service only) | `NimbusJwtEncoder` (HS256 via `OctetSequenceKey` / `ImmutableSecret`) |
| Token validation (MVC services) | `spring-boot-starter-oauth2-resource-server` + `NimbusJwtDecoder` |
| Token validation (API Gateway) | Reactive Spring Security `oauth2ResourceServer().jwt()` + `NimbusReactiveJwtDecoder` |
| Signing algorithm | HS256 with Base64-encoded 256-bit+ `JWT_SECRET` |
| Claims | `sub` (user UUID), `iss` (`JWT_ISSUER`), `aud` (`JWT_AUDIENCE`), `iat`, `exp` (1 hour) |

**Clarification:** Using `spring-boot-starter-oauth2-resource-server` configures Spring Security to validate self-issued JWT bearer tokens cleanly. It does **not** imply implementing an external OAuth 2.0 / OIDC login flow.

**Issuer & Token Issuance Policy:**
- **Only User Service** holds `NimbusJwtEncoder` and issues user access tokens during `POST /api/auth/login`.
- Both API Gateway and every downstream microservice validate signature, `exp`, `iss`, and `aud`.

**Security Trade-off of Shared Symmetric Key (HS256):**
- **Pro:** Simple configuration; stateless validation across all services without an auth-server call.
- **Con:** Any service holding `JWT_SECRET` has the technical capability to sign tokens.
- **Mitigation (V1):** Acceptable for a 5-day portfolio project. Production upgrade path is asymmetric RS256/ES256 where only User Service holds the private key and publishes a JWK Set (`jwk-set-uri`).

---

## 7. Schema Migration Strategy

### Decision: Flyway (`spring-boot-starter-flyway` + `flyway-mysql`) with Hibernate `ddl-auto=validate`

| Component | Configuration |
|---|---|
| Starter | `org.springframework.boot:spring-boot-starter-flyway` |
| MySQL module | `org.flywaydb:flyway-mysql` (BOM-managed) |
| Hibernate DDL mode | `validate` |
| Migration location | `src/main/resources/db/migration/` |
| Naming convention | `V{version}__{description}.sql` |

---

## 8. Google Gemini API Integration

### Decision: Direct REST API Integration via Spring `RestClient` with `gemini-3.5-flash-lite`

Instead of adding an external AI SDK dependency (`com.google.genai:google-genai`), Analytics Service calls the Gemini REST API directly using Spring's `RestClient`:

| Criteria | Decision |
|---|---|
| HTTP Client | Spring `RestClient` (configured with explicit connect & read timeouts) |
| Endpoint | `https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent` |
| Authentication | `x-goog-api-key` HTTP header (never logged or placed in URL query strings) |
| Default Model | `gemini-3.5-flash-lite` (officially recommended by Google; updated from baseline `gemini-3.8-flash` due to provider availability and recommendation) |
| Structured Output | `generationConfig.responseMimeType = "application/json"` + `responseJsonSchema` |
| Timeouts (Client) | Connect: 3s, Read: 40s (configurable via `GEMINI_CONNECT_TIMEOUT`, `GEMINI_READ_TIMEOUT`) |
| Timeouts (Gateway) | POST insight route: 60s (`analytics-insights-post-route`), GET monthly trends: 70s (`analytics-monthly-trends-route`), Global: 15s |
| Failure Handling | Handles HTTP 4xx/5xx, quota exhaustion (429), model unavailability (404/503), timeouts, and malformed JSON; never fabricates AI output |

**Insight Generation & Retrieval Strategy:**
- `POST /api/analytics/insights`: Deterministically calculates spending summary, calls Gemini REST API, validates JSON response, persists in `analytics_db`, returns `201 Created` (or sanitized `503 Service Unavailable` if Gemini fails). If the month has zero recorded expenses, returns `422 Unprocessable Entity`.
- `GET /api/analytics/insights`: Retrieves previously persisted insights from `analytics_db` (`200 OK`) with offset pagination.
- Normal analytics endpoints (`/summary`, `/monthly`, `/categories`, `/top-categories`) remain 100% functional when Gemini is unavailable.
- Persisted snapshots are immutable: subsequent additions or deletions of expenses do not retroactively alter the historical financial snapshot stored inside the insight.

**Runtime Verification Status:** Fully verified during Day 3. Exactly one live generation request was dispatched through the API Gateway, returning `201 Created` with 2,891 ms latency, exactly 3 actionable recommendations, and valid MySQL native JSON array (`recommendations`) and JSON object (`summary_data`) storage.

**Reference:** [Google AI Gemini API Models & Structured Outputs](https://ai.google.dev/gemini-api/docs/models)

---

## 9. Internal Service Authentication & Dependency Decoupling

### Decision: Shared Service Credential (`X-Service-Token`) + Non-Circular Expense CUD Push

- Public Gateway routes never expose `/internal/**`.
- Internal endpoints enforce a dedicated Spring Security filter chain (`@Order(1)`) validating `X-Service-Token` against `INTERNAL_SERVICE_SECRET` (constant-time check).
- `GET /internal/expenses/category-total` additionally requires the authenticated user's `Authorization: Bearer <token>` and verifies `sub == userId`.
- `POST /internal/alerts/evaluate` receives the already-committed total from Expense Service so Alert Service never calls back into Expense Service during expense CUD.

---

## 10. Financial Rounding Strategy

### Decision: Exact Integer Smallest-Currency-Unit (Paise) Allocation

- All monetary inputs validated to `<= 2` decimal places (`DECIMAL(12,2)`).
- Equal splits convert `totalAmount` to `long` paise (`movePointRight(2).longValueExact()`), divide by `N`, and distribute the `remainder` paise (`+1` paisa each to the first `remainder` participants) before converting back to `BigDecimal.valueOf(paise, 2)`.
- Guarantees zero floating-point arithmetic, exact sum equality, and zero-sum group balances.

---

## 11. Maven & Docker Configuration

| Criteria | Decision |
|---|---|
| Maven version | `3.9.9` (via Maven Wrapper `mvnw` in each service) |
| Java version | `21` |
| Docker build image | `maven:3.9.9-eclipse-temurin-21-alpine` |
| Docker runtime image | `eclipse-temurin:21-jre-alpine` |
| Compose file | `docker-compose.yml` at repository root |

---

## 12. Dependency Compatibility Matrix

| Dependency | Version | Compatible With |
|---|---|---|
| Java (Temurin) | 21.0.12.1 | Spring Boot 4.0.10 ✅ |
| Spring Boot | 4.0.10 | Java 17–25, Spring Framework 7 ✅ |
| Spring Cloud | 2025.1.5 (Oakwood) | Spring Boot 4.0.10 ✅ |
| Spring Cloud Gateway | BOM-managed (`gateway-server-webflux`) | Spring Cloud 2025.1.5 ✅ |
| Springdoc OpenAPI | 3.0.3 | Spring Boot 4.0.x ✅ |
| MySQL Server | 8.4 LTS (`mysql:8.4`) | Connector/J 8.4+ & Flyway 10.15+/11+ ✅ |
| Flyway | BOM-managed (`starter-flyway` + `flyway-mysql`) | Spring Boot 4.0.10 & MySQL 8.4 ✅ |
| Spring Security JWT | BOM-managed (`oauth2-resource-server` + Nimbus) | Spring Boot 4.0.10 ✅ |
| Gemini REST API | Direct `RestClient` (`gemini-3.5-flash-lite`) | Zero extra SDK dependencies ✅ |

---

## 13. Hibernate Direct JDBC UTC Temporal Persistence (Day 4D)

### Decision: Enable `hibernate.jdbc.time_zone: UTC` and `hibernate.type.java_time_use_direct_jdbc: true`

- **Observed Defect in Hibernate `7.2.25.Final`**: When `hibernate.type.java_time_use_direct_jdbc` defaults to `false`, Hibernate's `TimestampJdbcType` calls `LocalDateTimeJavaType.unwrap(..., java.sql.Timestamp.class)` -> `Timestamp.valueOf(localDateTime)`, which computes epoch milliseconds using `TimeZone.getDefault()`. On a non-UTC JVM (such as Windows IST `UTC+05:30`) connected to MySQL with `serverTimezone=UTC`, UTC `LocalDateTime` values were shifted by `-05:30` before storage—even when `hibernate.jdbc.time_zone: UTC` was set.
- **Resolution**: Configure both `spring.jpa.properties.hibernate.jdbc.time_zone: UTC` and `spring.jpa.properties.hibernate.type.java_time_use_direct_jdbc: true` across all five database-backed services (`user-service`, `expense-service`, `analytics-service`, `splitting-service`, `alert-service`), binding `LocalDateTime` directly via JDBC 4.2 without legacy `java.sql.Timestamp` conversion.
- **Verification Boundary**: Verified on the non-UTC Windows IST JVM via raw SQL `DATE_FORMAT` and JDBC 4.2 `LocalDateTime` assertions for `expense-service`, `splitting-service`, and `alert-service` (`-Pmysql-rollback`). `user-service` and `analytics-service` share the identical configuration and entity types (`LocalDateTime`/`LocalDate`), though their raw UTC persistence has not yet been independently tested on a non-UTC JVM.

---

## 14. Testing & Build Runtime Conventions (Day 2 & Day 4D Learnings)

### Decision: Explicit Mockito Java Agent Loading via Surefire
On Java 21+, ByteBuddy/Mockito dynamic attachment at test runtime is restricted and triggers JVM warnings or permission errors on restricted platforms (e.g., Windows named-pipe restrictions). We configure Maven to resolve the dependency path at build time and attach the Java agent at JVM initialization:
```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-dependency-plugin</artifactId>
    <executions>
        <execution>
            <goals>
                <goal>properties</goal>
            </goals>
        </execution>
    </executions>
</plugin>
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-surefire-plugin</artifactId>
    <configuration>
        <argLine>-javaagent:"${org.mockito:mockito-core:jar}"</argLine>
    </configuration>
</plugin>
```
*Note:* The path must be enclosed in double quotes (`"${org.mockito:mockito-core:jar}"`) to prevent JVM argument splitting when the user home path contains spaces.

### Decision: Spring Bean Constructor Selection
When a Spring-managed bean declares multiple constructors (e.g. for testing convenience alongside production injection), Spring Boot 4 cannot infer which constructor to autowire and falls back to looking for a no-arg constructor. The production constructor receiving `@Value` or bean parameters must be explicitly annotated with `@Autowired`.

### Decision: Staged Inter-Service Feature Flags
Services that invoke downstream dependencies scheduled for future milestones defaulted integration flags to `false` during earlier days (`ALERT_SERVICE_ENABLED=false` during Day 2/3) and are enabled (`ALERT_SERVICE_ENABLED=true` in `.env.example` and `docker-compose.yml`) for the completed stack.

### Decision: Opt-In `-Pmysql-rollback` Isolated Real-MySQL Integration Profile
To verify actual Spring/Hibernate/MySQL transaction participation, `EntityManager.flush()`, and cross-transaction rollback without Testcontainers, H2 substitution, or polluting default CI/offline unit tests:
- Real-MySQL tests are tagged `@Tag("mysql-rollback")` and excluded from default `.\mvnw.cmd test` (`<surefire.excludedGroups>mysql-rollback</surefire.excludedGroups>`), preserving all 536 unit/slice/context tests.
- Running `.\mvnw.cmd test -Pmysql-rollback` activates `-Dgroups=mysql-rollback` against a dedicated ephemeral `mysql:8.4` `--tmpfs` container bound to `127.0.0.1:3308` (`expenses_rollback_test`, `splitting_rollback_test`, `alerts_rollback_test`), guarded pre-DataSource/pre-Flyway via `ApplicationContextInitializer` and live `SELECT DATABASE()` checks.

---

## 15. Unresolved Decisions & Pending Verifications

| Item | Status | Notes |
|---|---|---|
| Live Gemini API key & model selection | Resolved (Day 3) | Switched to `gemini-3.5-flash-lite`; verified live HTTP 201 structured JSON response |
| Live Expense-to-Alert Service integration | Resolved (Day 4C) | `ALERT_SERVICE_ENABLED=true` enabled; bounded synchronous post-commit push + budget-read reconciliation verified |
| Database transaction rollback live integration tests | Resolved (Day 4D) | 8 opt-in `-Pmysql-rollback` tests passing (`2` Expense, `2` Splitting, `4` Alert) against isolated MySQL 8.4 (`127.0.0.1:3308`) |
| Non-UTC raw UTC persistence check (`user-service`, `analytics-service`) | Partially Pending | Both services align on `hibernate.jdbc.time_zone: UTC` + `java_time_use_direct_jdbc: true`; raw non-UTC JVM MySQL tests not independently run for those two services |
| Latest Docker image rebuild & Day 5 E2E / Swagger browser verification | Resolved (Day 5A–5C) | Rebuilt 7 healthy containers, re-verified ledger isolation & security live (`Day 5B`), and passed **16/16** interactive Swagger UI checks across 5 definitions / 32 public operations (`Day 5C`) |
| Final regression (`JwtTokenServiceTest`), security audit & docs sign-off | Resolved (Day 5D.3) | Confirmed 536 default + 8 real-MySQL = 544 passing tests; `postman/ai-expense-tracker.postman_collection.json` statically validated (32 ops); secret/history audit clean |
| Postman runtime import check & GitHub publication | Pending Owner Action | Postman collection not runtime-executed; manual Git staging, commit, and remote push pending |
| Flyway MySQL 8.4 log warning | Documented | Flyway logs community edition compatibility warning for MySQL 8.4, but schemas execute and validate cleanly |
| Exact Springdoc 3.0.x patch | Resolved | `3.0.3` confirmed compatible with Boot `4.0.10` across all services and Gateway |
| Primary key strategy | Resolved | `CHAR(36)` UUID consistent across all entities and Flyway DDL |

---

## 16. Browser Frontend

### Decision: React + TypeScript + Vite

| Component | Version / Convention |
|---|---|
| React / React DOM | `19.3.1` |
| TypeScript | `5.7.3` |
| Vite | `6.4.6` |
| Icons | `lucide-react 0.468.0` |
| Dependency reproducibility | Exact resolved versions recorded in `frontend/package-lock.json` |
| API origin | Relative `/api/**`; Vite proxies to `VITE_API_PROXY_TARGET` (default `http://127.0.0.1:8080`) |
| Authentication | User Service JWT kept in browser `sessionStorage`; sent only as `Authorization: Bearer` |

The browser client is a separate presentation layer, not a seventh backend service. It communicates only with the public API Gateway, introduces no database or inter-service coupling, and is not included in Docker Compose. Use `npm ci` and `npm run build` from `frontend/` for a reproducible production build.
