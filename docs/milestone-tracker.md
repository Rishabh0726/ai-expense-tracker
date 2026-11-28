# Milestone Tracker — AI-Powered Expense Tracker

> **Last updated:** 2026-11-28 (Day 1C — API Gateway Implementation and Security)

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
| D2.1 | Expense entity + Flyway migration | ⏳ | `expenses` table (`DECIMAL(12,2)`, `CHAR(36)`) | Hibernate `validate` passes |
| D2.2 | Expense CRUD + filtering | ⏳ | `userId` from JWT `sub`; `@Digits` <= 2 decimals; category/month filters | 201/200/204; 403 for non-owner |
| D2.3 | Internal endpoints (`/internal/expenses/**`) | ⏳ | Requires valid user JWT + `X-Service-Token`; blocked at Gateway | 403 without valid `X-Service-Token` |
| D2.4 | Post-commit budget evaluation call | ⏳ | Commits DB tx first, computes total, calls Alert Service with bounded timeout | Committed expense succeeds if Alert fails |
| D2.5 | Unit tests for expense CRUD & auth | ⏳ | Ownership, validation, internal auth tests | `./mvnw test` passes |

---

## Day 3 — Analytics and Gemini AI

**Prerequisite:** Day 2 complete

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D3.1 | Analytics DB + Flyway | ⏳ | `ai_insights` table created | Hibernate `validate` passes |
| D3.2 | Expense Service `RestClient` | ⏳ | Calls `/internal/expenses/user` with JWT + `X-Service-Token` & timeouts | Handles unavailability gracefully |
| D3.3 | Deterministic metrics | ⏳ | Summary, monthly trends, category breakdown, top categories | Verified with known test data |
| D3.4 | Gemini REST integration (`RestClient`) | ⏳ | Calls `gemini-3.8-flash` (configurable) with `x-goog-api-key` & JSON schema | Live API call verified (pending key/quota) |
| D3.5 | Insight persistence & graceful fallback | ⏳ | `POST /insights` persists; `GET /insights` retrieves; `503` on failure | Normal analytics work when Gemini is down |
| D3.6 | Unit tests for analytics & Gemini client | ⏳ | Math accuracy & error-handling tests (`@MockitoBean`) | `./mvnw test` passes |

---

## Day 4 — Splitting and Alerts

**Prerequisite:** Day 3 complete

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D4.1 | Splitting DB + Flyway | ⏳ | All 4 tables created | Hibernate `validate` passes |
| D4.2 | Group & member management | ⏳ | Creator auto-added; validates user via User Service | 403 for non-members/non-creators |
| D4.3 | Exact integer-paise equal splitting | ⏳ | Paise quotient + remainder distribution; zero float | Non-divisible sums equal total exactly |
| D4.4 | Balances & settlement suggestions | ⏳ | Zero-sum group balances; simplified settlements | Sum of all balances = `0.00` |
| D4.5 | Alerts DB + Budget CRUD | ⏳ | `budgets` (with `last_evaluated_at`) + `alerts` tables | Unique constraint enforced |
| D4.6 | Internal evaluation & reconciliation | ⏳ | `POST /internal/alerts/evaluate` (`X-Service-Token`), stale timestamp guard, monotonic alerts | Duplicate alerts prevented |
| D4.7 | Unit tests (splitting + alerts) | ⏳ | Paise math, zero-sum, thresholds, stale guard | `./mvnw test` passes |

---

## Day 5 — Integration and Delivery

**Prerequisite:** Day 4 complete

| ID | Task | Status | Acceptance Criteria | Verification |
|---|---|---|---|---|
| D5.1 | Full Docker Compose startup | ⏳ | All 7 containers start and pass health checks | `docker-compose up` succeeds |
| D5.2 | End-to-end & security verification | ⏳ | Full flow via `:8080`; `/internal/**` unreachable via Gateway; cross-user denied | All checks pass |
| D5.3 | Swagger UI (Springdoc 3.0.x) & Postman | ⏳ | Aggregated Swagger UI at `:8080`; Postman collection complete | Verified in browser/Postman |
| D5.4 | Final README, secret audit, GitHub prep | ⏳ | No secrets committed; docs match implementation | Clean `git status` & `grep` |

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

---

## Pending Issues

| Issue | Impact | Resolution Plan |
|---|---|---|
| Live Gemini API key & quota | Unverified at runtime | Verify `gemini-3.8-flash` live call on Day 3 |
| Application context / integration tests | Pending business schemas & Flyway migrations | Add `@SpringBootTest` & unit tests per service starting Day 1B |
| MySQL host port 3306 WinNAT binding | Loopback host port 3306 blocked by Windows excluded port range | MySQL runs cleanly on internal Docker network `mysql:3306` without host port exposure |
