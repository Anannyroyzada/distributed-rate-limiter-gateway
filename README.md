# Distributed Rate Limiter + API Gateway

Spring Cloud Gateway + Redis (Lua) distributed rate limiter.

## Run locally

```bash
docker compose up --build
curl -H 'X-API-Key: demo' localhost:8080/api/orders/1
curl localhost:8080/api/products/1
```

Or run the fat jar against any Redis 7:

```bash
./gradlew :gateway:bootJar
REDIS_HOST=127.0.0.1 java -jar gateway/build/libs/gateway.jar
```

## Build / test

```bash
./gradlew build          # compiles, unit tests + Testcontainers integration tests
./gradlew :benchmarks:run
```

## Configuration

Routes live in `gateway/src/main/resources/application.yml`. The rate-limit
filter uses the standard Gateway `args:` form (a positional shortcut cannot
carry named fields):

```yaml
filters:
  - name: RateLimit
    args:
      capacity: 100            # token bucket burst size
      refillRate: 50           # tokens per second
      cost: 1                  # tokens per request
      windowMs: 60000          # sliding window length
      maxRequests: 200         # sliding window limit
      scope: per-api-key       # global | per-ip | per-api-key | per-tenant
      algorithm: token-bucket  # token-bucket | sliding-window
      failurePolicy: fail-closed
```

## Architecture

- Gateway (reactive, Netty) with a custom `RateLimit` filter.
- Redis token bucket / sliding-window log via atomic Lua (`EVALSHA`, Redis `TIME`).
- Sliding window dedups on the `X-Request-Id` header, so retries are idempotent;
  without the header every request gets a unique member.
- Resilience4j circuit breaker + bulkhead around Redis calls.
- Micrometer -> Prometheus -> Grafana.

## Failure modes

- fail-open: allow on Redis errors, increment `ratelimit.failopen.total`.
- fail-closed: `503 {"error":"rate limiter unavailable"}` on Redis errors.
- Circuit opens after 50% failure over 20 calls, half-open after 10s.
- Limiter Redis calls are bounded at 250 ms, so fail-open/fail-closed decide fast
  during a partition instead of waiting for the 5 s command timeout.
- The Redis connection is warmed up at startup, so the DNS + TCP connect cost
  never lands on the first user request.

## Verified end-to-end (2026-12-09)

| Scenario | Result |
|----------|--------|
| `GET /api/orders/1` | `200`, `X-RateLimit-Limit: 100`, `Remaining: 99` |
| 260 parallel `/api/products` requests (limit 200) | exactly `200x200` + `60x429`, zset size 200 |
| Duplicate `X-Request-Id` | allowed, not double-counted |
| Redis stopped, fail-closed route | `503` in ~284 ms |
| Redis stopped, fail-open route | `200` in ~279 ms |
| Redis restarted | `200` in ~20 ms |

Load/chaos scenarios remain in `load-tests/` (Gatling + k6).
