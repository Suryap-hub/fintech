# Explaining this project in interviews

## 30-second pitch
> "I built a transaction-processing backend in Java 21 and Spring Boot. Users get JWT auth, open accounts, and deposit, withdraw and transfer money. The interesting part is correctness under concurrency: transfers use row-level locks acquired in a fixed order, so parallel requests can't double-spend or deadlock, and I proved that with integration tests that fire parallel requests at a real PostgreSQL in Testcontainers. Every money API is idempotent through an Idempotency-Key backed by Redis and a unique constraint. After the commit, events go to Kafka, where a simulated rule-based risk engine, a notification service and an audit service consume them independently."

## Walk through one transfer (the question you will get most)
1. `TransactionController` validates the DTO (`@Valid`) and requires the `Idempotency-Key` header.
2. `IdempotencyService` checks Redis, then PostgreSQL. A new key takes a Redis `SET NX` lock and a row in `idempotency_keys` (UNIQUE).
3. `TransactionService` checks ownership, resolves the destination (cached id lookup), and records **PENDING** (commit), then publishes `TransactionCreated`.
4. It marks the transaction **PROCESSING** (commit).
5. `LedgerService` runs in **one DB transaction**: lock both accounts `FOR UPDATE` (lower id first), check active status, currency and funds, debit and credit, write two ledger entries, mark **SUCCESS**, commit.
6. On `TransactionFailedException` the ledger rolls back and the transaction is marked **FAILED** with a reason. The API returns 422 with the failed transaction.
7. `TransactionSuccessful` or `TransactionFailed` goes to Kafka. The risk, notification and audit consumers process it asynchronously.
8. The idempotency record stores the outcome, so a retry returns the same response.

## Likely questions (with short answers)

**Java / Spring**
1. *Why BigDecimal for money?* Binary floating point can't represent 0.1 exactly. Compare BigDecimals with `compareTo`, because `equals` also compares scale (2.0 ≠ 2.00).
2. *Why records for DTOs and not for entities?* JPA entities need a no-arg constructor, mutability and proxies. Records are final and immutable.
3. *Constructor vs field injection?* Constructor injection gives final fields, makes dependencies explicit, is easy to test without Spring, and the object can't be half-built.
4. *What does `@Transactional` do, and what is self-invocation?* A proxy opens and commits a DB transaction around the method. Calling another `@Transactional` method on `this` skips the proxy, which is why `TransactionRecorder` and `LedgerService` are separate beans.
5. *Why is `TransactionService` not @Transactional?* So each state (PENDING, PROCESSING, FAILED) commits on its own and a failure is still recorded.
6. *What is `open-in-view: false`?* It stops lazy loading in controllers, so all DB work happens in services and N+1 queries can't hide in serialization.
7. *How do you avoid N+1 queries?* `@EntityGraph` on the history queries.

**Concurrency**
8. *Optimistic vs pessimistic locking?* Optimistic uses `@Version`: no locks, the loser gets an exception and retries. It suits rare conflicts. Pessimistic uses `FOR UPDATE`: others wait. It suits hot rows like balances. This project uses both, each for a reason.
9. *How do you prevent deadlocks?* Always acquire locks in the same global order (by account id), plus a lock timeout.
10. *Isolation levels?* READ COMMITTED plus explicit row locks. You could also discuss REPEATABLE READ and SERIALIZABLE (retry on serialization failure).
11. *How did you test it?* A `CountDownLatch` releases 10–20 threads at once against real PostgreSQL. Assert exact success counts, the final balance, and that the ledger sum equals the balance.

**Idempotency**
12. *Why is the database unique constraint needed if Redis already has SET NX?* Redis can be down, evicted or restarted. The constraint is the durable, atomic guarantee, and Redis is the fast path.
13. *Same key, different body?* Reject with 422. The key is bound to a hash of the request.
14. *Is a failed transfer replayed?* Yes. A business failure is a real outcome. Only unexpected errors free the key for a retry.

**Security**
15. *How does JWT work here, and how can you log out a stateless token?* Signed claims, verified on every request with no session. Logout puts the token's `jti` in a Redis denylist until the token expires.
16. *Why refresh tokens, and why rotate them?* Short-lived access tokens limit the damage from a leak. Rotation (single-use via `GETDEL`) means a stolen refresh token stops working after one use.
17. *Why BCrypt?* It's slow and salted by design, which makes brute-forcing stolen hashes expensive. Cost 12.
18. *Why 404 instead of 403 for someone else's account?* It avoids revealing which ids exist (an IDOR/enumeration defence).
19. *Why is CSRF disabled?* Tokens are sent in a header, not a cookie, so browsers don't attach them automatically.

**Kafka / Redis / system design**
20. *Why Kafka instead of synchronous calls?* Decoupling, speed, and fault isolation. New consumers don't need changes to the transfer code.
21. *At-least-once delivery: how do you handle duplicates?* Idempotent consumers backed by UNIQUE constraints on event id.
22. *How do you keep ordering?* Key = transaction id → same partition → ordered.
23. *What if the app crashes after commit but before publishing?* The event is lost. The fix is the Transactional Outbox, which I'd add next.
24. *Why not cache balances?* A stale balance is a correctness bug. Only immutable data is cached.
25. *How would you scale this?* It's a stateless app, so run N instances behind a load balancer. Redis-based rate limits and idempotency already work across instances. Add partitions and consumers. Use PostgreSQL read replicas for history. Move consumers to separate services when team or scale needs it.
26. *Why a monolith?* One deployable is simpler to build, test and reason about. The event contracts already allow splitting it later.

**Testing**
27. *`@WebMvcTest` vs `@SpringBootTest`?* A slice (controllers only, mocks for services, fast) vs the full application context.
28. *Why Testcontainers instead of H2?* Locking, CHECK constraints and SQL behaviour differ between databases. Tests should run on the real one.

## Resume bullet points (truthful: no invented numbers)
- Built a transaction-processing backend in **Java 21 / Spring Boot** with JWT auth (access and rotating refresh tokens), role-based access and BCrypt, exposing 25+ versioned REST endpoints documented with OpenAPI.
- Prevented double-spending and deadlocks with **PostgreSQL row-level locking in a consistent order**, database CHECK constraints and a double-entry ledger, and verified this with **concurrent integration tests using Testcontainers**.
- Made payment APIs **idempotent** using Idempotency-Keys backed by **Redis** (SET NX locks, replay cache) and a PostgreSQL unique constraint. Added Redis rate limiting and a token denylist.
- Decoupled risk checks, notifications and auditing through **Kafka** events with idempotent consumers, retries and dead-letter topics. Implemented a simulated rule-based risk engine.
- Containerized the stack with **Docker Compose** (app, PostgreSQL, Redis, Kafka). Added Actuator health probes, Prometheus metrics, a Grafana dashboard and request correlation IDs.

Before any interview, be ready to open `LedgerService`, `IdempotencyService` and `ConcurrencyAndIdempotencyIntegrationTest` and explain them line by line.
