package com.ratelimiter.core.model;

import java.util.Objects;

/**
 * Immutable result of a rate-limit decision.
 *
 * @param allowed      whether the request is permitted
 * @param remaining    remaining capacity after this decision
 * @param resetAtMs    epoch millis when the limit resets (approx)
 * @param retryAfterMs millis to wait before retrying (0 if allowed)
 */
public record RateLimitResult(boolean allowed, long remaining, long resetAtMs, long retryAfterMs) {

    public RateLimitResult {
        if (remaining < 0) throw new IllegalArgumentException("remaining must be >= 0");
        if (resetAtMs < 0) throw new IllegalArgumentException("resetAtMs must be >= 0");
        if (retryAfterMs < 0) throw new IllegalArgumentException("retryAfterMs must be >= 0");
    }

    public static RateLimitResult allowed(long remaining, long resetAtMs) {
        return new RateLimitResult(true, remaining, resetAtMs, 0L);
    }

    public static RateLimitResult rejected(long remaining, long resetAtMs, long retryAfterMs) {
        return new RateLimitResult(false, remaining, resetAtMs, retryAfterMs);
    }
}
