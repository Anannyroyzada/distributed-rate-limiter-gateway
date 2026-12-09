# ADR 001: Redis over in-memory rate limiting

## Status
Accepted

## Context
Rate limits must be enforced consistently across gateway instances.

## Decision
Use Redis 7 as the shared rate-limit store with atomic Lua scripts.

## Consequences
- Shared state across instances; consistent enforcement.
- Added network hop; mitigated by co-locating Redis and using EVALSHA.
- Fail-open/fail-closed policies handle Redis unavailability.
