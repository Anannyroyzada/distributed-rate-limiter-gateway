# ADR 002: Lua scripts over WATCH/MULTI

## Status
Accepted

## Context
Need atomic read-modify-write for token bucket and sliding window under concurrency.

## Decision
Use Redis Lua scripts executed via EVALSHA, with NOSCRIPT fallback to EVAL.

## Consequences
- Single round-trip; atomic execution on Redis.
- Scripts use Redis TIME to avoid clock skew.
- Idempotent under retry via requestId dedup (sliding window).
