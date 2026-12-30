# FinTech Transaction Processing System

A banking/payment **backend** built with Java 21 and Spring Boot 3.5. You can register, open accounts, deposit, withdraw and transfer money. Transfers are safe under concurrency, every money API accepts an **Idempotency-Key**, a **simulated rule-based risk engine** runs asynchronously over **Kafka**, and notifications and an audit trail are kept.

> Learning project. It is **not** a real bank and makes no claim of regulatory compliance. The risk engine is a set of fixed rules, **not** a real fraud-detection model. No performance numbers are claimed because none have been benchmarked.

## Tech stack (and why each piece is here)

| Technology | Used for | Why it is needed |
|---|---|---|
| Spring Boot 3.5 / Java 21 | Web API, dependency injection | Industry-standard Java backend stack |
| PostgreSQL + Flyway | All business data, versioned schema | ACID transactions and row locks are required to move money safely |
| Spring Data JPA / Hibernate | Repositories, entities | Less boilerplate; `@Version` and `@Lock` give optimistic and pessimistic locking |
| Spring Security + JWT (jjwt) + BCrypt | Stateless authentication, USER/ADMIN roles | No server sessions; passwords are stored only as slow hashes |
| Redis | Rate limiting, idempotency locks and replay, refresh tokens and logout denylist, one small cache | Shared by all instances, with automatic expiry (TTL); losing this data is harmless |
| Kafka | Transaction and fraud events feed the risk, notification and audit consumers | Slow and optional work runs asynchronously, so a transfer never waits for an email |
| Testcontainers | Integration tests on real PostgreSQL, Redis and Kafka | Proves locking and constraints on the real database, not a fake one |
| Actuator, Micrometer, Prometheus, Grafana | Health checks, metrics, dashboard | Shows how the system behaves while it runs |
| springdoc OpenAPI | Swagger UI | Interactive, always up-to-date API documentation |

## Architecture

```
            ┌──────────────────────── Spring Boot application (one deployable) ────────────────────────┐
HTTP ──►  CorrelationIdFilter ─► JwtAuthenticationFilter ─► RateLimitFilter(Redis) ─► Controllers
            │                                                                             │ DTOs + @Valid
            │                                                                          Services
            │     AuthService  AccountService  TransactionService ─► IdempotencyService (Redis + PG)
            │                                        │
            │                        TransactionRecorder (PENDING/PROCESSING/FAILED, own commits)
            │                        LedgerService (row locks, balances, ledger entries, SUCCESS)
            │                                        │ after commit
            │                                   EventPublisher ──► Kafka topic fintech.transaction-events
            │                                                           │
            │            ┌──────────────────────────┬───────────────────┴───────────┐
            │     group risk-engine          group notification-service      group audit-service
            │     RiskEngine (rules) ──► fraud_alerts ──► topic fintech.fraud-alerts ──► notify + audit
            └──────────────────────── Repositories (JPA) ─► PostgreSQL ────────────────────────────────┘
```

The system is a **modular monolith**: the "risk", "notification" and "audit" services are separate Kafka **consumer groups** inside one application. Each can be split into its own microservice later without changing the events, but running one deployable keeps the project understandable. See [docs/DESIGN.md](docs/DESIGN.md).

## Run it

### Prerequisites
- **JDK 21+** (the app runs on 21 and newer)
- **Docker Desktop** (for PostgreSQL, Redis and Kafka)
- IntelliJ IDEA, or Maven 3.9+

### 1. Create your `.env` (secrets are never committed)
```bash
cp .env.example .env        # Windows PowerShell:  Copy-Item .env.example .env
```
Then edit `.env` and set **JWT_SECRET** to a Base64 string of at least 32 random bytes:
```bash
openssl rand -base64 48
# PowerShell: [Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 }))
```

### 2a. Run everything in Docker
```bash
docker compose up --build
```
### 2b. Or run the infrastructure in Docker and the app from IntelliJ (best for development)
```bash
docker compose up -d postgres redis kafka
```
Then run `FintechApplication` in IntelliJ. The app reads the same `.env` file.

### 3. Try it
- **Swagger UI:** http://localhost:8080/swagger-ui.html. Log in, click **Authorize**, and paste the `accessToken`.
- **IntelliJ:** open `requests.http` and run the requests from top to bottom. Tokens and ids are saved automatically.
- **Health:** http://localhost:8080/actuator/health
- **Monitoring (optional):** `docker compose --profile monitoring up --build`, then open Grafana at http://localhost:3000 (user `admin`, password = `GRAFANA_ADMIN_PASSWORD`). The dashboard is under **FinTech → FinTech API**.

### Tests
```bash
mvn test
```
- Unit and controller tests always run (no Docker needed).
- Integration tests start real PostgreSQL, Redis and Kafka with Testcontainers. They are **skipped automatically if Docker is not running**.

## API overview

All responses share one shape: `{ "success", "message", "data", "timestamp" }`.

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/api/v1/auth/register` | public | Create a customer (role USER) |
| POST | `/api/v1/auth/login` | public | Access token (15 min) and refresh token (7 days) |
| POST | `/api/v1/auth/refresh` | public | Rotate tokens (the old refresh token becomes invalid) |
| POST | `/api/v1/auth/logout` | user | Revoke the current access token (and optionally the refresh token) |
| GET/PUT | `/api/v1/users/me` | user | Read or update the profile |
| PUT | `/api/v1/users/me/password` | user | Change password (signs out other sessions) |
| POST | `/api/v1/accounts` | user | Open a SAVINGS/CURRENT account in INR/USD/EUR (max 5) |
| GET | `/api/v1/accounts` | user | List my accounts (paginated) |
| GET | `/api/v1/accounts/{id}` | user | Account details |
| GET | `/api/v1/accounts/{id}/balance` | user | Available balance (always read from the database) |
| POST | `/api/v1/accounts/{id}/close` | user | Close an empty account |
| POST | `/api/v1/transactions/deposit` | user + `Idempotency-Key` | Deposit |
| POST | `/api/v1/transactions/withdraw` | user + `Idempotency-Key` | Withdraw |
| POST | `/api/v1/transactions/transfer` | user + `Idempotency-Key` | Transfer to any account number |
| GET | `/api/v1/transactions` | user | History: filter `status,type,accountId,from,to`; `page,size,sort` |
| GET | `/api/v1/transactions/{transactionId}` | user | One transaction and its status |
| GET | `/api/v1/notifications` | user | My notifications (`unreadOnly=true`) |
| PATCH | `/api/v1/notifications/{id}/read` | user | Mark as read |
| GET | `/api/v1/admin/users` | admin | Search users |
| PATCH | `/api/v1/admin/users/{id}/status` | admin | Activate or deactivate a user |
| GET | `/api/v1/admin/accounts` | admin | Search accounts |
| PATCH | `/api/v1/admin/accounts/{id}/status` | admin | Freeze, unfreeze or close |
| GET | `/api/v1/admin/transactions` | admin | Search all transactions |
| GET/PATCH | `/api/v1/admin/fraud-alerts` | admin | Review risk alerts |
| GET | `/api/v1/admin/audit-logs` | admin | Audit trail |

**Status codes:** 200 OK · 201 created or transaction succeeded · 400 validation error · 401 not authenticated · 403 wrong role · 404 not found or not yours · 409 conflict or concurrent duplicate · 422 business rule or transaction FAILED · 429 rate limited · 500 unexpected error (details only in logs).

## Project structure
```
src/main/java/com/project/fintech/
  config/        properties, correlation-id filter, cache, OpenAPI, admin bootstrap
  controller/    REST endpoints (HTTP only, no business logic)
  dto/           request/response records with validation
  entity/        JPA entities and enums
  exception/     custom exceptions and GlobalExceptionHandler
  repository/    Spring Data repositories and filter Specifications
  security/      JWT, filters, SecurityConfig
  service/       business logic: accounts, transactions, ledger, idempotency
  kafka/         events, publisher, topic and error-handling config
  redis/         rate limiter, token store, idempotency store
  risk/          simulated rule-based risk engine (Strategy pattern)
  notification/  simulated email/SMS/in-app notifications
  audit/         audit trail service and Kafka consumer
  mapper/        entity to DTO mapping
src/main/resources/db/migration/   Flyway SQL migrations
```

## Further reading
- [docs/DESIGN.md](docs/DESIGN.md): schema, concurrency, idempotency, and the Redis and Kafka decisions
- [docs/INTERVIEW.md](docs/INTERVIEW.md): how to explain the project, likely questions, and resume bullet points
