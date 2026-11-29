# AI-Powered Expense Tracker

> **⚠️ This project is under active development. Features described below represent the planned architecture. See the [Milestone Tracker](docs/milestone-tracker.md) for current implementation status.**

A backend-focused personal finance management platform built with Java microservices. Demonstrates expense tracking, group expense splitting (Splitwise-style), budget alerts, and AI-powered spending insights using Google Gemini.

## Planned Architecture

```
┌─────────────────────────────────────────────────────┐
│                   Client (Postman)                  │
└──────────────────────┬──────────────────────────────┘
                       │ :8080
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
                └────────┬────────┘
                    ┌────┴────┐
                    ▼         ▼
              ┌──────────┐ ┌──────────┐
              │analytics │ │ Gemini   │
              │   _db    │ │ REST API │
              └──────────┘ └──────────┘
```

## Technology Stack

| Technology | Purpose |
|---|---|
| Java 21 LTS | Language runtime |
| Spring Boot 4.0.10 | Application framework |
| Spring Cloud 2025.1.5 | Microservices BOM & Gateway (`gateway-server-webflux`) |
| Spring Security + OAuth2 Resource Server | Authentication, Nimbus JWT (`NimbusJwtEncoder`/`Decoder`) |
| Spring Data JPA / Hibernate | Data persistence |
| MySQL 8.4 LTS | Relational database |
| Google Gemini REST API | AI-powered financial insights (`RestClient`) |
| Flyway | Database migrations (`spring-boot-starter-flyway`) |
| Docker & Docker Compose | Containerization |
| Springdoc OpenAPI 3.0.x | API documentation (Swagger UI) |
| JUnit 5 & Mockito | Testing |
| Maven 3.9.9 (Wrapper) | Build tool |

## Planned Features

- [x] Project documentation and architecture design
- [x] User registration and JWT authentication (User Service + API Gateway)
- [x] Personal expense CRUD with category/monthly filtering (Expense Service)
- [ ] Monthly and category-wise analytics
- [ ] AI-generated spending insights (Google Gemini)
- [ ] Group expense splitting with exact paise allocation & balance calculation
- [ ] Settlement suggestions
- [ ] Budget management with threshold alerts
- [x] Centralized API Gateway routing & reactive JWT security
- [x] Docker Compose deployment (MySQL, User Service, Expense Service, API Gateway)
- [x] Swagger API documentation (Centralized Gateway Swagger UI)
- [ ] Postman collection

## Services

| Service | Port | Database | Responsibility |
|---|---:|---|---|
| API Gateway | 8080 | — | Routing, reactive JWT validation |
| User Service | 8081 | users_db | Registration, login, JWT issuance, profiles |
| Expense Service | 8082 | expenses_db | Personal expense CRUD |
| Analytics Service | 8083 | analytics_db | Spending analytics, AI insights |
| Splitting Service | 8084 | splitting_db | Group expenses, balances |
| Alert Service | 8085 | alerts_db | Budgets, threshold alerts |

## Prerequisites

- Java 21 LTS
- Docker Desktop
- Maven 3.9+ (or use the included Maven Wrapper)
- Google Gemini API key (for AI features)

## Quick Start (Planned)

```bash
# 1. Clone the repository
git clone https://github.com/your-username/ai-expense-tracker.git
cd ai-expense-tracker

# 2. Create environment file
cp .env.example .env
# Edit .env with your credentials

# 3. Start all services
docker-compose up --build

# 4. Access the application
# API Gateway:  http://localhost:8080
# Swagger UI:   http://localhost:8080/swagger-ui.html
```

## Project Documentation

| Document | Description |
|---|---|
| [Project Blueprint](docs/project-blueprint.md) | Complete architecture and system design |
| [Technical Decisions](docs/technical-decisions.md) | Technology choices and trade-offs |
| [Database Design](docs/database-design.md) | Schema definitions and ER diagrams |
| [API Contracts](docs/api-contracts.md) | Complete API specification |
| [Development Guidelines](docs/development-guidelines.md) | Coding and security standards |
| [Milestone Tracker](docs/milestone-tracker.md) | Implementation progress |

## Development Timeline

| Day | Focus |
|---|---|
| Day 1 | Infrastructure, User Service, API Gateway |
| Day 2 | Expense Service |
| Day 3 | Analytics Service, Gemini AI Integration |
| Day 4 | Splitting Service, Alert Service |
| Day 5 | Integration, Testing, Documentation |

## License

This project is a portfolio demonstration. See individual dependency licenses for third-party terms.
