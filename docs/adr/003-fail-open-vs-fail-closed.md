# ADR 003: Fail-open vs fail-closed default

## Status
Accepted

## Context
When Redis is unavailable, gateway must choose availability vs strictness.

## Decision
Default failure policy is fail-closed for paid/critical routes and fail-open for best-effort routes; configurable per route. Circuit breaker wraps Redis calls.

## Consequences
- Predictable degradation; operators choose per route.
- Fail-open increments ratelimit.failopen.total for observability.
