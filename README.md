# Idempotency Starter

Idempotency support for Spring Boot 3.5 and Java 21. Clients opt in per request by sending an `Idempotency-Key` header on `POST` or `PATCH`. Requests without the header are not affected.

## Behavior

| Situation | Result |
|---|---|
| First request | Executed; status, content type and body are stored |
| Retry with the same key and payload | Stored response is replayed, the handler is not invoked, and `Idempotent-Replayed: true` is added |
| Same key, different payload | `422` |
| Same key while the first request is still running | `409` with `Retry-After` |
| Response is 5xx or an exception is thrown | The key is released, so a retry executes for real |
| After the TTL (`idempotency.ttl`, default 24h) | The key is treated as new; a scheduled job purges expired rows |
| `IN_PROGRESS` claim older than `idempotency.lock-timeout` (crashed node) | Taken over by the next request through compare-and-set |

Client errors (4xx) are stored and replayed too. 5xx responses are not.

## Configuration

```yaml
idempotency:
  header-name: Idempotency-Key
  ttl: 24h
  lock-timeout: 60s
  methods: POST,PATCH
  cleanup-interval: 10m
```

## Design

- `IdempotencyStore` is an interface, implemented by `JpaIdempotencyStore`. The filter depends on the abstraction, so the storage can be swapped (for example Redis) without touching it.
- `RequestFingerprinter` is a strategy interface, implemented by `Sha256RequestFingerprinter`.
- `IdempotencyFilter` only orchestrates. Key validation lives in `IdempotencyKeyValidator` and JSON error rendering in `IdempotencyErrorWriter`.
- `AcquireResult` is a sealed interface handled with a pattern-matching `switch`, so the compiler enforces that every outcome is covered.
- Dependencies are injected through constructors, configuration is a `@ConfigurationProperties` record, and `Clock` is injected so TTL can be tested without sleeping.

## Trade-offs and production notes

- The key is the primary key, so the database is the lock. This is correct across multiple instances and needs no in-memory locking.
- Keys are global. In a multi-tenant system, prefix them with the tenant or user id.
- Bodies are stored as text, which suits JSON. Use a BLOB column or object storage for large or binary payloads.
- `ddl-auto: update` and H2 are for development only. Use PostgreSQL with Flyway or Liquibase in production.

## Tests

```bash
mvn test
```

The integration tests prove that a second call returns the first result with the handler executed once, including under 8 concurrent requests, and cover TTL expiry, payload mismatch, 5xx release and stale-claim takeover.
