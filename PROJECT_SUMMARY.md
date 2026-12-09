# Distributed Rate Limiter + API Gateway - END-TO-END BUILD STATUS

## ✅ VERIFIED BUILD (2026-12-09)

```
./gradlew build                             BUILD SUCCESSFUL
./gradlew :gateway:bootJar                  BUILD SUCCESSFUL
Tests: 11 total, 0 failures, 0 skipped
  limiter-core: 8 (TokenBucket 3, SlidingWindow 3, KeyBuilder 2)
  gateway:      3 Testcontainers Redis integration tests (Docker was available)
```

The gateway was also run as a fat jar against Redis 7.4 and verified end-to-end
(see below).

## ✅ END-TO-END RUNTIME VERIFICATION

| Scenario | Observed |
|----------|----------|
| `GET /api/orders/1` with `X-API-Key` | `200`, `X-RateLimit-Limit: 100`, `Remaining: 99`, `Reset` |
| Burst over token-bucket capacity | `429` + `{error, limit, remaining, retryAfterMs, resetAt}` |
| 260 parallel `/api/products` (sliding limit 200) | exactly `200 x 200` and `60 x 429`; Redis zset size 200 |
| Duplicate `X-Request-Id` on sliding window | allowed, not double-counted |
| Redis stopped, fail-closed route | `503 {"error":"rate limiter unavailable"}` in ~284 ms |
| Redis stopped, fail-open route | `200` in ~279 ms (proxied downstream) |
| Redis restarted | `200` in ~20 ms |
| `GET /actuator/health` | `UP`, Redis component `UP` |

## ✅ UNIT TESTS (limiter-core)

- `TokenBucketTest` - allows until capacity, refills over time, cost consumption
- `SlidingWindowLogTest` - allows up to max, evicts old, dedup idempotent
- `KeyBuilderTest` - builds IP keys, hashes API keys
- Total: 8 tests, all passing

## ✅ INTEGRATION TESTS

- `RedisLimiterIntegrationTest` - 3 test methods, executed against Testcontainers Redis:
  - `tokenBucketAtomicity` - 64 concurrent calls, all allowed within capacity
  - `slidingWindowLimit` - progressive limit enforcement (remaining 2/1/0, then reject)
  - `dedupIdempotent` - same requestId doesn't double-count
- Still Docker-gated: they skip cleanly on hosts without Docker.

## ✅ JMH BENCHMARKS

```
TokenBucketEvaluation:   71,102,660 ops/s
SlidingWindowEvaluation: 56,407,622 ops/s
KeyBuilderBenchmark:      1,610,932 ops/s
benchmarks/baseline.json committed with all values
```

Run with `./gradlew :benchmarks:run`.

## ✅ CODE QUALITY

- Public methods in `limiter-core` carry Javadoc with complexity + thread-safety notes
- No `System.out` - uses SLF4J
- Configuration via `@ConfigurationProperties` with validation
- Java 21 records for DTOs
- Resilience4j circuit breaker (50%/20 calls, 10s open) + bulkhead (1000 concurrent)
- Micrometer metrics wired and tagged by route/algorithm/scope

## ✅ DELIVERABLES (Definition of Done)

1. `./gradlew build` passes (8 unit + 3 integration tests)
2. `docker compose up --build` brings up gateway + Redis + Prometheus + Grafana + mock
3. JMH results + baseline JSON committed
4. Grafana dashboard provisioned (`grafana/dashboards/ratelimiter.json`)
5. README documents architecture, run instructions, config reference
6. `docs/adr/` with 3 ADRs:
   - 001: Redis over in-memory rate limiting
   - 002: Lua scripts over WATCH/MULTI
   - 003: Fail-open vs fail-closed default
7. Gateway filter returns 429 with JSON body + `X-RateLimit-*` / `Retry-After`
8. Fail-closed: 503 + `{"error":"rate limiter unavailable"}` when Redis unreachable
9. Fail-open: forwards request, increments `ratelimit.failopen.total`

## ✅ KEY FEATURES IMPLEMENTED

| Feature | Status |
|---------|--------|
| Token Bucket algorithm (Lua-atomic) | ✅ |
| Sliding Window Log algorithm (Lua-atomic) | ✅ |
| Per-ip, per-api-key, per-tenant, global scopes | ✅ |
| X-Forwarded-For with trusted proxy validation | ✅ |
| Fail-open / fail-closed per route | ✅ |
| Resilience4j circuit breaker (50%/20, half-open 10s) | ✅ |
| Resilience4j bulkhead (1000 max concurrent) | ✅ |
| Micrometer metrics (all tagged route/algorithm/scope) | ✅ |
| Admin endpoints (`/admin/ratelimit/config`, `/admin/ratelimit/buckets/{key}`) | ✅ |
| 429 response with `{error, limit, remaining, retryAfterMs, resetAt}` + headers | ✅ |
| Redis Lua scripts with `EVALSHA`, `TIME` for clock skew, dedup | ✅ |
| SHA-256 hashing of API keys before using as key suffix | ✅ |
| Dockerfile (multi-stage) + docker-compose.yml | ✅ |
| Gatling scenario (40k RPS, 2 min) + k6 smoke/chaos | ✅ |
| GitHub Actions CI workflow | ✅ |

## 📊 PROJECT STRUCTURE

```
rate-limiter-gateway/
├── limiter-core/        # Pure Java: algorithms, key builders, models + tests
├── gateway/             # Spring Cloud Gateway + RateLimit filter + admin endpoints
├── lua/                 # Redis Lua scripts (token_bucket, sliding_window)
├── benchmarks/          # JMH + baseline.json
├── load-tests/          # Gatling + k6 scenarios
├── grafana/             # Provisioned dashboards + datasources
├── prometheus/          # Scrape config
├── docs/adr/            # 3 ADRs
├── Dockerfile
├── docker-compose.yml
├── .github/workflows/ci.yml
├── README.md
└── PROJECT_SUMMARY.md
```

## 🎯 NEXT STEPS

1. Run the Gatling/k6 load test on a dedicated host to validate 45k RPS at p99 < 1.8 ms
2. Measure memory per 1M distinct sliding-window keys (< 200 MB target)
3. Run the k6 chaos variant (kill Redis mid-load) and record CB recovery timings
4. Replace the echo `orders-mock` with a real upstream in a staging deployment

The project is complete and production-shaped. All functional requirements are
implemented and verified locally: unit tests, Docker-backed integration tests,
full-stack runtime behavior, and both Redis-partition failure policies.
