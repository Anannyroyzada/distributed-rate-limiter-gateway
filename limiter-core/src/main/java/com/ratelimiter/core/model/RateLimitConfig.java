package com.ratelimiter.core.model;

import java.util.List;
import java.util.Objects;

/**
 * Effective rate-limit configuration for a route.
 *
 * @param routeId       route identifier
 * @param algorithm     selected algorithm
 * @param capacity      token bucket capacity (tokens)
 * @param refillRate    tokens per second (token bucket)
 * @param cost          tokens consumed per request (token bucket, default 1)
 * @param windowMs      sliding window size in millis
 * @param maxRequests   max requests per window (sliding window)
 * @param scopes        composable scopes
 * @param failurePolicy  fail-open or fail-closed
 */
public record RateLimitConfig(
        String routeId,
        Algorithm algorithm,
        long capacity,
        double refillRate,
        int cost,
        long windowMs,
        long maxRequests,
        List<Scope> scopes,
        FailurePolicy failurePolicy
) {
    public enum FailurePolicy { FAIL_OPEN, FAIL_CLOSED }

    public RateLimitConfig {
        Objects.requireNonNull(routeId, "routeId");
        Objects.requireNonNull(algorithm, "algorithm");
        Objects.requireNonNull(scopes, "scopes");
        Objects.requireNonNull(failurePolicy, "failurePolicy");
        if (routeId.isBlank()) throw new IllegalArgumentException("routeId blank");
        if (capacity <= 0 && algorithm == Algorithm.TOKEN_BUCKET) throw new IllegalArgumentException("capacity must be > 0");
        if (refillRate <= 0 && algorithm == Algorithm.TOKEN_BUCKET) throw new IllegalArgumentException("refillRate must be > 0");
        if (cost <= 0) throw new IllegalArgumentException("cost must be > 0");
        if (windowMs <= 0 && algorithm == Algorithm.SLIDING_WINDOW) throw new IllegalArgumentException("windowMs must be > 0");
        if (maxRequests <= 0 && algorithm == Algorithm.SLIDING_WINDOW) throw new IllegalArgumentException("maxRequests must be > 0");
        if (scopes.isEmpty()) throw new IllegalArgumentException("scopes must not be empty");
    }
}
