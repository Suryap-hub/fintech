# Design decisions

This file explains **why** the system is built the way it is. Each section maps to code you can open.

---

## 1. Layered architecture

```
Controller  →  Service  →  Repository  →  PostgreSQL
 (HTTP)        (rules)      (JPA)
```

- **Controllers** handle HTTP only: parse the request, run `@Valid`, pick the status code. They contain no business logic.
- **Services** own the business rules and database-transaction boundaries (`@Transactional`).
- **Repositories** are Spring Data interfaces. Filtering uses `Specification`s (`repository/Specs.java`).
- **DTOs** (Java records) keep the API separate from the entities. A client can never set `balance`, `status` or `id`.
- **One error path:** every exception goes through `GlobalExceptionHandler` and comes back as the same JSON shape, never with a stack trace.

**Patterns used where they help:** Strategy (`RiskRule`, `NotificationSender`), a state machine (`BankTransaction.markProcessing/markSuccess/markFailed`), DTO/Mapper, and Repository. SOLID "O" (open/closed): adding a risk rule means adding one `@Component` and changing nothing else.

---

## 2. Database schema (`db/migration/V1__init_schema.sql`)

| Table | Key points |
|---|---|
| `users` | `email` UNIQUE (stored lowercase), `password_hash` (BCrypt), `enabled` flag for activation/deactivation |
| `roles`, `user_roles` | Many-to-many; composite PK `(user_id, role_id)` |
| `accounts` | `account_number` UNIQUE from a **sequence**; `balance NUMERIC(19,2)` with **CHECK (balance >= 0)**; `version` for optimistic locking; FK to `users`; index on `user_id` |
| `transactions` | `reference UUID` UNIQUE (the public ID); CHECK constraints on type, status, currency and `amount > 0`; a CHECK that each type has exactly the accounts it needs; indexes for history (`source_account_id, created_at`), (`destination_account_id, created_at`), risk rules (`initiated_by, created_at`) and admin filters (`status, created_at`) |
| `transaction_entries` | Ledger: one immutable DEBIT/CREDIT row per account change, with `balance_after` |
| `idempotency_keys` | **UNIQUE (user_id, idempotency_key)**, the real idempotency guarantee; `request_hash` |
| `fraud_alerts` | UNIQUE `(transaction_id, rule_code)`, so a redelivered event cannot duplicate an alert |
| `notifications` | UNIQUE `(event_id, user_id, channel)`, which makes the consumer idempotent |
| `audit_logs` | Append-only; `event_id` UNIQUE for de-duplication; indexes on action, actor and entity |

**Decisions worth explaining:**
- **Money is `NUMERIC(19,2)` in the database and `BigDecimal` in Java**, never `double`. `0.1 + 0.2 != 0.3` in floating point.
- **Invalid states are rejected by the database itself** (CHECK, UNIQUE, FK). The application validates first, and the database is the last line of defence against bugs and race conditions.
- **Public IDs are UUIDs** (`transactions.reference`). Sequential ids are never exposed for transactions, so they can't be enumerated.
- **Flyway owns the schema.** Hibernate runs with `ddl-auto=validate`: it only checks that the entities match and never changes tables.
- **The ledger:** balances are stored for fast reads, and every change is also written to `transaction_entries`. `SUM(credits) - SUM(debits)` must equal the balance, and the integration tests check this.

---

## 3. Transaction processing and concurrency (`service/TransactionService`, `service/LedgerService`)

```
validate → PENDING (commit) → event CREATED
        → PROCESSING (commit)
        → LedgerService: lock rows, check rules, move money, write entries, SUCCESS (ONE commit) → event SUCCESSFUL
          business failure → rollback → FAILED + reason (commit) → event FAILED
```

`TransactionService` is deliberately **not** `@Transactional`. Each state is committed on its own, so a FAILED transaction is still recorded and visible. The money movement itself is **one atomic database transaction**: money is never half-moved.

| Problem | Mechanism | Where |
|---|---|---|
| Double spending / lost update: two withdrawals both read balance 500 | **Pessimistic lock** `SELECT … FOR UPDATE` (`@Lock(PESSIMISTIC_WRITE)`): the second request waits until the first commits, then sees the new balance | `AccountRepository.findByIdForUpdate` |
| Deadlock: A→B and B→A at the same time | **Lock ordering:** always lock the lower account id first | `LedgerService.transfer` |
| Waiting forever on a lock | Lock timeout of 5 s → 409 "account is busy, retry" | `@QueryHints(lock.timeout)` |
| Negative balance caused by a bug | `CHECK (balance >= 0)` in the database | schema |
| Admin changes an account while a transfer runs | Same row lock in `AccountService.changeStatus`; `@Version` as a safety net for any other update | `AccountService`, `Account.version` |
| App crashes mid-way | `TransactionRecoveryJob` marks PENDING/PROCESSING older than 5 min as FAILED. This is safe because an uncommitted ledger step moved no money | `TransactionRecoveryJob` |
| Duplicate request (retry, double click) | Idempotency keys (section 4) | `IdempotencyService` |

**Why pessimistic rather than only optimistic locking for balances?** Hot accounts get many concurrent writes. With optimistic locking, most of those writes would fail and have to retry. Row locks queue them instead, and each lock is held only for a few milliseconds. `@Version` is still there for rarely-contended updates.

**Isolation level:** the default READ COMMITTED plus explicit row locks is enough. SERIALIZABLE would also work, but the application would then have to retry on serialization failures.

These guarantees are proven by `ConcurrencyAndIdempotencyIntegrationTest`: 10 parallel withdrawals of 100 from 500 give exactly 5 successes and a final balance of 0, and 20 opposing transfers finish with no deadlock and the total amount of money conserved.

---

## 4. Idempotency (`service/IdempotencyService`, `redis/RedisIdempotencyStore`)

The client sends `Idempotency-Key: <uuid>` with each deposit, withdrawal or transfer.

1. **Redis fast path:** `idem:{user}:{key}` is either `COMPLETED|hash|txId`, which replays the original result immediately, or `PROCESSING|hash`, which returns 409.
2. **PostgreSQL durable path:** a lookup in `idempotency_keys` covers the case where Redis was restarted.
3. **First request:** Redis `SET NX` (lock with TTL) → `INSERT` into `idempotency_keys` (the **UNIQUE constraint** is the final guarantee, even when Redis is down) → run the operation → store the outcome.
4. **Same key with a different body** → 422. The key is bound to a SHA-256 hash of the request.
5. **Unexpected errors** release the key so the client can retry. **Business failures** (e.g. insufficient funds) are real outcomes and are replayed.

Replays return the same status code and body, plus the header `Idempotent-Replayed: true`.

---

## 5. Redis: every use and why

| Use | Key | Why Redis (and not PostgreSQL or memory) |
|---|---|---|
| Rate limiting | `rate:{user or ip}:{minute}` via an atomic Lua `INCR`+`EXPIRE` | Every app instance must share the counter, and it must expire. The database would be too slow for a check on every request |
| Refresh tokens | `refresh:{sha256}` + `user-refresh:{userId}` | Naturally expiring session data. `GETDEL` makes each token single-use (rotation). Only hashes are stored |
| Logout denylist | `denylist:{jti}` with TTL = remaining token lifetime | JWTs cannot be "deleted". The denylist entry disappears when the token would have expired anyway |
| Idempotency | `idem:{user}:{key}` | Fast replay and concurrency lock. PostgreSQL remains the source of truth |
| Cache | `account-id-by-number` (1 h TTL) | An account number never changes its id, so this cache can never be stale |

**Deliberately NOT cached:** balances and transactions. They change constantly, and a stale balance in a payment system is a correctness bug, not just a UX issue.

**If Redis fails:** rate limiting fails open, idempotency falls back to the database constraint, and cache errors are logged and skipped. Auth refresh and logout do need Redis, which is acceptable (users just log in again).

---

## 6. Kafka: why asynchronous (`kafka/`, `risk/`, `notification/`, `audit/`)

Without Kafka, a transfer request would also have to run the risk rules, send an email and SMS, and write audit rows. That makes the request slower, and if the SMS provider is down, the transfer fails. With events:

- The transfer commits and returns immediately. Consumers work in the background.
- Each consumer is a separate **consumer group** (`risk-engine`, `notification-service`, `audit-service`), so each one receives every event independently.
- Adding a new consumer (e.g. analytics) needs **no change** to the transfer code.
- **Ordering:** the message key is the transaction id, so all events of one transaction land on the same partition and arrive in order.
- **Reliability:** `acks=all` plus an idempotent producer. A consumer that fails retries 3 times, and then the message goes to a `.DLT` (dead-letter) topic.
- **Duplicates:** Kafka is *at-least-once*, so every consumer is idempotent, backed by the UNIQUE constraints on `event_id` and `(transaction_id, rule_code)`.

**Known limitation (on purpose):** events are published after the database commit. If the app crashes in the milliseconds between commit and send, that event is lost. The production fix is the **Transactional Outbox pattern**: write the event to an `outbox` table in the same database transaction, and let a relay publish it.

---

## 7. Security

- **BCrypt (cost 12)** for passwords. Password rules are enforced at registration.
- **Access token:** a JWT (HS256), 15 minutes, carrying `sub`, `roles` and `jti`. The secret comes from the environment only, and the app refuses to start if it is missing or shorter than 256 bits.
- **Refresh token:** a random 256-bit opaque value, stored as a hash, single-use, rotated on each refresh, 7 days.
- **Every request reloads the user**, so deactivation takes effect immediately.
- **Roles:** URL rules in `SecurityConfig` **and** `@PreAuthorize` on `AdminController` (defence in depth).
- **Ownership checks:** other users' accounts and transactions return **404**, not 403, so ids cannot be probed.
- **Brute force:** login, register and refresh are limited to 10 per minute per IP. Login errors never reveal whether an email exists.
- **Safe errors:** no stack traces or SQL in responses; 500 errors return a generic message.
- **Logs:** passwords and tokens are never logged (`toString` is overridden on sensitive DTOs), and emails and phone numbers are masked in notification logs.
- **Stateless:** CSRF is disabled because tokens travel in the `Authorization` header, not cookies.

---

## 8. Observability

- **Correlation ID:** `X-Correlation-Id` is accepted or generated, put into every log line (MDC), returned in the response, and carried inside Kafka events.
- **Structured logs:** the `docker` profile logs JSON (ECS format).
- **Actuator:** `/actuator/health` (liveness and readiness probes) and `/actuator/prometheus`.
- **Custom metrics:** `fintech_transactions_total{type,status}`, `fintech_transaction_processing_seconds` (histogram → p95), `fintech_fraud_alerts_total{rule,severity}`, `fintech_idempotency_replays_total`, `fintech_ratelimit_rejected_total`.
- **Grafana dashboard** provisioned automatically from `monitoring/`.

---

## 9. Honest limitations and next steps

- No FX: transfers need the same currency on both sides.
- Deposits are simulated (no payment gateway).
- The risk engine is a few fixed rules, not a model, and it only raises alerts; it does not block payments.
- Kafka publishing is not transactional (see Outbox above).
- Single-node Kafka, Redis and PostgreSQL in docker-compose (no replication).
- The recovery job runs on every instance. That is safe because of row locks; ShedLock would make it run once.
