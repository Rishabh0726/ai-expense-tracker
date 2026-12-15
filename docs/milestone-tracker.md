# Milestone Tracker — AI-Powered Expense Tracker

> **Last updated:** 2026-12-15 (Approved browser-client scope addition)

---

## Status Legend

| Symbol | Meaning |
|---|---|
| ✅ | Complete and verified |
| 🔄 | In progress |
| ⏳ | Not started |
| ❌ | Blocked |

---

## Phase 0 & 0.1 — Project Initialization and Technical Corrections

| ID | Task | Status | Verification | Notes |
|---|---|---|---|---|
| P0.1 | Workspace environment audit | ✅ | Commands executed | Java 21, Git 2.53, Docker 29.9.3 |
| P0.2 | Technology compatibility verification | ✅ | Official Spring/MySQL/AI docs | Boot 4.0.10, Cloud 2025.1.5, Springdoc 3.0.3, MySQL 8.4 |
| P0.3–P0.12 | Core documentation & config files | ✅ | Files created & updated | Consistent baseline across all 10 files |
| P0.13 | Architecture consistency audit | ✅ | Corrected in Phase 0.1 | Bidirectional dependency, internal auth, paise math, Gemini REST |

---

## Day 1 — Foundation, User Service, Gateway

**Prerequisite:** Phase 0 & 0.1 approved

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D1.1 | Initialize Maven projects (6 services) | ✅ | Spring Boot `4.0.10`, Cloud `2025.1.5`, Maven Wrapper `3.9.9` | `.\mvnw.cmd -q dependency:resolve compile` exited `0` for all 6 services |
| D1.2 | Docker Compose with MySQL 8.4 | ✅ | MySQL 8.4 starts, 5 DBs & `caching_sha2_password` users created, isolation verified | `docker compose up -d mysql` healthy (`8.4.13`); `SHOW DATABASES` + `ERROR 1044` cross-DB denial verified |
| D1.3 | User entity + Flyway (`starter-flyway`) | ✅ | `users` table created with `CHAR(36)` UUID | `V1__create_users_table.sql` executed on MySQL 8.4 (`users_db`); Hibernate `validate` passed |
| D1.4 | User registration (`BCryptPasswordEncoder`) | ✅ | Email uniqueness, returns DTO without hash | `POST /api/auth/register` verified: `201` on new, `409` on duplicate |
| D1.5 | User login + `NimbusJwtEncoder` | ✅ | HS256 JWT with `sub`, `iss`, `aud`, `exp` (1h) | `POST /api/auth/login` verified: `200` + JWT on valid, `401` on invalid |
| D1.6 | Profile endpoints + OAuth2 Resource Server | ✅ | `NimbusJwtDecoder` validates protected endpoints | `GET/PUT /api/users/me` (`200`/`401`) and `GET /api/users/{id}` (`200`) verified |
| D1.7 | API Gateway (`gateway-server-webflux`) | ✅ | Routes `/api/auth/**`, `/api/users/**`, business routes; excludes `/internal/**` | 26-step E2E via `http://localhost:8080` verified; `/internal/**` returns `403`; unavailable svc returns `503` |
| D1.8 | Gateway reactive JWT validation | ✅ | `NimbusReactiveJwtDecoder` enforces auth on protected routes | `.\mvnw.cmd verify` (17/17 tests) + E2E verified (`401` on missing/expired/tampered/bad-claims) |
| D1.9 | Unit tests for JWT + registration | ✅ | Tests pass for Nimbus JWT gen/validation, BCrypt, WebMvc | `.\mvnw.cmd verify`: 29 tests run, 0 failures, 0 errors, exit `0` |

---

## Day 2 — Expense Service

**Prerequisite:** Day 1 complete

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D2.1 | Expense entity + Flyway migration | ✅ | `expenses` table (`DECIMAL(12,2)`, `CHAR(36)`, UUID PK, CHECK `amount > 0`) | `V1__create_expenses_table.sql` applied on `expenses_db` (`installed_rank=1`, `success=1`); Hibernate `validate` passed |
| D2.2 | Expense CRUD + filtering | ✅ | 7 public REST endpoints (`/api/expenses/**`); `userId` from JWT `sub`; `@Digits(10,2)` precision; category/month filters | Verified via Gateway (`:8080`): 201 Created, 200 OK, 204 No Content; cross-user 404 ID-enumeration protected |
| D2.3 | Internal endpoints (`/internal/expenses/**`) | ✅ | `GET /internal/expenses/user` & `GET /internal/expenses/category-total`; requires valid user JWT + constant-time `X-Service-Token` | Gateway rejects (403); direct network tests verify 403 on missing/invalid token, 401 on missing JWT, 403 on userId mismatch, 200 on valid credentials (exact 150.30 & 0.00 totals) |
| D2.4 | Post-commit budget evaluation call | ✅ | Commits DB tx first, computes category total, calls Alert Service via bounded `RestClient`; alert failure does not fail expense | Verified post-commit architecture; integration defaulted to `ALERT_SERVICE_ENABLED=false` until Day 4 Alert Service |
| D2.5 | Unit, security, and context tests | ✅ | Full CRUD, ownership isolation, financial precision, controller security, internal auth filter, constructor injection | 115 tests passed (0 failures, 0 errors, 10.9s duration); Mockito Java agent with quoted path; 42/42 live E2E checks passed |
| D2.6 | API Gateway regression test suite | ✅ | Gateway routes `/api/expenses/**` and Swagger specs; excludes `/internal/**` | All 17 API Gateway automated tests rerun and passed by project owner in external PowerShell |

---

## Day 3 — Analytics and Gemini AI

**Prerequisite:** Day 2 complete

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D3.1 | Analytics DB + Flyway | ✅ | `ai_insights` table created (`id`, `user_id`, `month`, `insight_text`, `recommendations` JSON, `summary_data` JSON, `model`, `generated_at DATETIME(6)`) | `V1__create_ai_insights_table.sql` applied on `analytics_db` (`installed_rank=1`, `success=1`); Hibernate `validate` passed; native MySQL JSON `ARRAY` and `OBJECT` storage confirmed |
| D3.2 | Expense Service `RestClient` | ✅ | Calls `/internal/expenses/user` with forwarded JWT + `X-Service-Token` & bounded timeouts (2s connect, 3s read) | Verified against mock and live containers; downstream failure returns sanitized HTTP 503; ownership and date validation enforced |
| D3.3 | Deterministic metrics | ✅ | Summary (`/summary`), monthly trends (`/monthly`), category breakdown (`/categories`), top categories (`/top-categories`) | Verified mathematically using Java `BigDecimal`; exact sums, daily averages, previous month comparisons, and spending directions match synthetic fixtures |
| D3.4 | Gemini REST integration (`RestClient`) | ✅ | Calls `gemini-3.5-flash-lite` with `x-goog-api-key`, structured JSON schema, 3s connect and 40s read timeouts | Verified via live single-generation call through Gateway (HTTP 201 Created, 2,891 ms latency, 3 actionable recommendations, valid schema); simulated upstream 404, 503, and socket timeouts handled gracefully |
| D3.5 | Insight persistence & graceful fallback | ✅ | `POST /insights` persists immutable financial snapshot; `GET /insights` retrieves paginated history from local DB; `503` on provider error | MySQL persistence verified; temporary expense addition/deletion proved snapshot immutability; history accessible during Expense Service outage; normal analytics endpoints 100% operational |
| D3.6 | Unit tests for analytics & Gemini client | ✅ | Math accuracy, error handling, security, and repository queries (`@MockitoBean`) | 130 Analytics automated tests passed (0 failures, 0 errors); 18 API Gateway tests passed (including dedicated route precedence and timeout verification) |

---

## Day 4 — Splitting, Alerts, Rollback & UTC Persistence Verification

**Prerequisite:** Day 3 complete

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D4.1 | Splitting DB + Flyway | ✅ | All 4 tables created (`expense_groups`, `group_members`, `shared_expenses`, `expense_splits`) | `V1__init_splitting_schema.sql` applied on `splitting_db`; Hibernate `validate` passed |
| D4.2 | Group & member management | ✅ | Creator auto-added; validates user via User Service (`201` on member add) | Live Gateway E2E & controller tests verified `403` for non-members/non-creators |
| D4.3 | Exact integer-paise equal splitting | ✅ | Paise quotient + remainder distribution; lexicographical UUID assignment; zero float | `EqualSplitCalculatorTest` + live E2E confirmed exact `333.34 / 333.33 / 333.33` splits |
| D4.4 | Balances & settlement suggestions | ✅ | Zero-sum group balances; greedy simplified settlements | `NetBalanceCalculatorTest`, `GreedySettlementCalculatorTest`, and live E2E verified sum = `0.00` |
| D4.5 | Alerts DB + Budget CRUD | ✅ | `budgets` (`DECIMAL(12,2)` limit, `DECIMAL(16,2)` aggregate snapshot, `DATETIME(6)`) + `alerts` (`DATETIME(6)`) | `V1__init_alert_schema.sql` applied on `alerts_db`; unique constraint `201`/`409`, `200` update, `204` cascade delete |
| D4.6 | Internal evaluation & reconciliation | ✅ | `POST /internal/alerts/evaluate` (`X-Service-Token`, `200 OK`), stale/equal `last_evaluated_at` guard, monotonic alerts, post-commit push | `ALERT_SERVICE_ENABLED=true`; bounded sync push + outage/reconciliation + live concurrency verified |
| D4.7 | Unit / WebMvc / context tests | ✅ | Paise math, zero-sum, thresholds, stale guard, Gateway JWT tampering fix | Splitting: 140 tests; Alert: 104 tests; Total unit/slice/context: **536 tests passing** |
| D4.8 | Isolated real-MySQL rollback & commit controls (`Day 4D`) | ✅ | Non-`@Transactional` `TransactionTemplate` + `EntityManager.flush()` rollback + commit controls against isolated MySQL 8.4 (`127.0.0.1:3308` `--tmpfs`); direct JDBC 4.2 UTC binding (`hibernate.jdbc.time_zone: UTC` + `java_time_use_direct_jdbc: true`) | Owner-confirmed `-Pmysql-rollback`: Expense **2**, Splitting **2**, Alert **4** = **8/8 passing**; **544 cumulative tests**; ephemeral MySQL removed cleanly |
| D4.9 | Documentation alignment (`Day 4E.1–4E.2`) | ✅ | `README.md`, `.env.example`, and `docs/*.md` aligned with implementation, 536+8 test breakdown, and honest verification boundaries | Approved by owner; local Git staging/commit pending manual owner action |

---

## Day 5 — Integration and Delivery

**Prerequisite:** Day 4 & Day 4E documentation checkpoint approved

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D5.1 | Full Docker Compose image rebuild (`Day 5A`) | ✅ | Rebuilt & started all 7 containers incorporating Day 4D UTC Hibernate properties; all pass health checks; `ALERT_SERVICE_ENABLED=true` | Confirmed 7/7 `expense-tracker-*` containers healthy and only `127.0.0.1:8080` host-published |
| D5.2 | Final end-to-end & security verification (`Day 5B`) | ✅ | Focused runtime verification via `:8080` covering auth/security, personal vs. shared ledger isolation, threshold alerts, and API cleanup | Verified personal/shared ledger isolation (INR 1000.00 shared split left INR 600.00 personal expenses, analytics, budget, and alert untouched), automatic 50/80/100% alerts, and security boundaries |
| D5.3 | Browser Swagger UI & Postman deliverable (`Day 5C–5D.1`) | ✅ | Interactive Swagger UI "Try it out" across all 5 definitions (32 public ops, 0 internal) & Postman collection v2.1 | Swagger UI: **16/16** checks passed (noting re-authorization needed when switching definitions); Postman v2.1 collection (`postman/ai-expense-tracker.postman_collection.json`, 32 ops) statically validated (not runtime-executed) |
| D5.4 | Final regression, security audit & docs sign-off (`Day 5D.1–5D.3`) | ✅ | `JwtTokenServiceTest` bit-flip hardening, full 536-test default regression (`544` cumulative), secret/history audit, and final docs alignment | Confirmed: **536** default + **8** real-MySQL = **544** tests passing; read-only secret, history, and `git diff --check` audit clean |
| D5.5 | Manual Git commit & GitHub publication | ⏳ | Stage remaining Day 5 changes, commit cleanly, configure remote if absent, and push `main` | Pending owner action |

---

## Approved Scope Change — Browser Client

| ID | Task | Status | Verification | Notes |
|---|---|---|---|---|
| UI.1 | React + TypeScript browser application | 🔄 | `npm run build` passes; local browser smoke confirmed sign-in and registration screens render and toggle | End-to-end API requests remain unverified because the local API Gateway at `127.0.0.1:8080` was not running during this work. Start Docker Compose before using authenticated features. |
| UI.2 | Connect UI to public Gateway routes | 🔄 | API client uses the documented `/api/**` contracts and Vite proxy | Runtime validation requires the backend stack; browser client does not call internal routes or service ports. |

---

## Architecture Audit Findings (Phase 0.1)

### REQUIRED Corrections

| ID | Finding | Correction |
|---|---|---|
| A1 | Insight generation via GET violates HTTP semantics | Use `POST /api/analytics/insights` for generation, `GET` for retrieval |
| A2 | Outdated Spring Boot 3.3 / Cloud 2023.0 / JJWT / Gemini 2.0 Flash / MySQL 8.0 | Upgraded to Spring Boot `4.0.10`, Cloud `2025.1.5` (`gateway-server-webflux`), Springdoc `3.0.3`, MySQL `8.4`, Nimbus JWT, direct Gemini REST (`gemini-3.8-flash`) |
| A3 | Bidirectional `Expense ↔ Alert` dependency risked circular calls | Expense CUD commits first, computes total, and pushes to `POST /internal/alerts/evaluate` (no callback). Budget CUD/reconciliation pulls `GET /internal/expenses/category-total` |
| A4 | Internal endpoints under `/api/**` risked Gateway exposure & lacked service auth | Moved to `/internal/**`, excluded from Gateway, protected by `X-Service-Token` (+ user JWT for user-scoped reads) |
| A5 | Generic `HALF_UP` splitting & overstated duplicate-expense guarantee | Replaced with exact integer-paise allocation; documented repeated-request duplicate limitation |

### RECOMMENDED Improvements

| ID | Finding | Recommendation |
|---|---|---|
| R1 | Out-of-order / stale budget evaluation | Added `budgets.last_evaluated_at` timestamp guard and monotonic threshold alerts |
| R2 | Misleading "fire-and-forget" wording for sync REST | Clarified as bounded synchronous REST with explicit error handling |
| R3 | Group creator membership | Auto-add creator as first group member |

### Day 2 Implementation Findings & Verified Patterns

| ID | Finding | Resolution |
|---|---|---|
| D2-F1 | Mockito dynamic self-attachment on Java 21 blocked by Windows sandbox named-pipe boundaries | Configured `maven-dependency-plugin:properties` and Surefire `<argLine>-javaagent:"${org.mockito:mockito-core:jar}"</argLine>` with double quotes to support paths with spaces |
| D2-F2 | Component constructor ambiguity when multiple constructors are declared (`AlertServiceClient`) | Spring Boot 4 requires explicit `@Autowired` on the target production constructor when multiple constructors exist; verified with regression tests |
| D2-F3 | Alert Service dependency during Day 2 | Alert Service is scheduled for Day 4; Expense Service alert client is disabled by default via `ALERT_SERVICE_ENABLED=false` until Day 4 |
| D2-F4 | Flyway MySQL 8.4 log warning | Flyway community edition emits a version compatibility warning for MySQL 8.4, but schema `V1__create_expenses_table.sql` executes and validates cleanly |
| D2-F5 | ID enumeration protection vs cross-user denial | Querying `findByIdAndUserId(id, userId)` correctly returns `404 Not Found` for non-owners, preventing ID harvesting while enforcing resource isolation |

### Day 3 Implementation Findings & Verified Patterns

| ID | Finding | Resolution |
|---|---|---|
| D3-F1 | Gemini model switch & availability | `gemini-3.8-flash` encountered 503 high-demand and `gemini-2.5-flash-lite` was 404 for new users; switched to officially recommended `gemini-3.5-flash-lite` across all configs |
| D3-F2 | Gateway & Gemini timeout alignment | Configured Gemini connect timeout (3s) and read timeout (40s); added dedicated Gateway routes: `analytics-insights-post-route` (60s response timeout) and `analytics-monthly-trends-route` (70s response timeout) placed before generic `analytics-route` |
| D3-F3 | RestClient response extraction wrapping SocketTimeoutException | Spring 7.0.11 `HttpMessageConverterExtractor` wraps `SocketTimeoutException` inside `RestClientException: Error while extracting response`; reproduced in diagnostic tests and fixed by raising read timeout to 40s and classifying nested root causes |
| D3-F4 | Sanitized snapshot deserialization error logging | Replaced raw exception message with safe exception simple class name in `AiInsightServiceImpl` to prevent any unintended data exposure while preserving `summaryData: null` fallback |
| D3-F5 | GatewayRouteConfigurationTest reactive web context | Spring Cloud Gateway Server Webflux requires a reactive web application context (`RANDOM_PORT`) so `ServerProperties` bean is created for `httpClientSslConfigurer` |

---

## Pending Issues & Deferred Verification

| Issue / Deferred Task | Status | Details & Requirements |
|---|---|---|
| Live Alert Service integration | Completed (Day 4C.3–4C.4) | `ALERT_SERVICE_ENABLED=true` enabled in `expense-service`; bounded synchronous post-commit REST notifications and live threshold alerts verified end-to-end |
| Database transaction rollback & UTC persistence tests | Completed (Day 4D) | 8 opt-in `-Pmysql-rollback` tests (`2` Expense, `2` Splitting, `4` Alert) passed against isolated MySQL 8.4 (`127.0.0.1:3308`) proving Spring transaction rollback, commit controls, and UTC direct JDBC 4.2 persistence (`hibernate.jdbc.time_zone: UTC` + `java_time_use_direct_jdbc: true`) |
| User & Analytics non-UTC raw UTC DB persistence | Unverified on non-UTC JVM | Both services share identical `hibernate.jdbc.time_zone: UTC` and `java_time_use_direct_jdbc: true` configuration; raw non-UTC JVM MySQL assertions were not independently executed for `user-service` or `analytics-service` |
| Shared-ledger isolation re-verification | Completed (Day 5B) | Verified cleanly on rebuilt Day 5 containers: INR 1000.00 shared expense left User A's INR 600.00 personal expenses, analytics metrics, budget spent, and `THRESHOLD_50` alert completely unchanged |
| Production Docker image rebuild & browser Swagger check | Completed (Day 5A & Day 5C) | Rebuilt 7 healthy containers (`Day 5A`) and completed **16/16** interactive Swagger UI checks across all 5 service definitions / 32 public operations (`Day 5C`; Swagger requires re-authorization when switching definitions) |
| Flyway MySQL 8.4 log warning | Documented | Flyway community edition emits a version compatibility warning for MySQL 8.4, but schemas execute and validate cleanly |
| MySQL host port 3306 WinNAT binding | Documented | Loopback host port 3306 blocked by Windows excluded port range; MySQL runs cleanly on internal Docker network `mysql:3306` without host port exposure |
| Retained synthetic accounts & groups | Documented | Synthetic verification accounts (`users_db`) and group/shared-expense fixtures (`splitting_db`) are retained because no public user-deletion or group-deletion endpoints exist in V1 and direct SQL deletion is prohibited; personal expenses/budgets/alerts were deleted via public APIs |
| Final Maven regression & security audit | Completed (Day 5D.3) | Post-`JwtTokenServiceTest` default regression passed (**536** tests: `29 + 115 + 130 + 140 + 104 + 18`; **544** cumulative with 8 real-MySQL tests); read-only secret, history, and `git diff --check` audit clean |
| Postman runtime smoke & GitHub publication | Pending Owner Push | Postman Collection v2.1 (`32` ops) is statically validated only (not runtime-executed); local `main` commit and GitHub remote push remain pending owner execution |
| Sequential monthly trends scalability trade-off | Documented | `GET /api/analytics/monthly` executes up to 12 sequential internal REST calls; mitigated for MVP by dedicated 70s Gateway timeout |
