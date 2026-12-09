package com.ratelimiter.core.algorithm;

import com.ratelimiter.core.model.RateLimitResult;

import java.util.concurrent.locks.ReentrantLock;

/**
 * In-memory, thread-safe token bucket.
 *
 * <p>Complexity: O(1) per {@link #tryConsume}. Thread-safe via a {@link ReentrantLock}.
 */
public final class TokenBucket {

    private final long capacity;
    private final double refillRatePerMs; // tokens per millisecond
    private final ReentrantLock lock = new ReentrantLock();
    private double tokens;
    private long lastRefillMs;

    public TokenBucket(long capacity, double refillRatePerSecond) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be > 0");
        if (refillRatePerSecond <= 0) throw new IllegalArgumentException("refillRate must be > 0");
        this.capacity = capacity;
        this.refillRatePerMs = refillRatePerSecond / 1000.0;
        this.tokens = capacity;
        this.lastRefillMs = System.currentTimeMillis();
    }

    /** Package/constructor for tests with explicit clock. */
    public TokenBucket(long capacity, double refillRatePerSecond, long nowMs) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be > 0");
        if (refillRatePerSecond <= 0) throw new IllegalArgumentException("refillRate must be > 0");
        this.capacity = capacity;
        this.refillRatePerMs = refillRatePerSecond / 1000.0;
        this.tokens = capacity;
        this.lastRefillMs = nowMs;
    }

    public RateLimitResult tryConsume(int cost, long nowMs) {
        if (cost <= 0) throw new IllegalArgumentException("cost must be > 0");
        lock.lock();
        try {
            refill(nowMs);
            if (tokens >= cost) {
                tokens -= cost;
                long resetAt = nowMs + (long) Math.ceil((capacity - tokens) / refillRatePerMs);
                return RateLimitResult.allowed((long) Math.floor(tokens), resetAt);
            }
            double deficit = cost - tokens;
            long retryAfter = (long) Math.ceil(deficit / refillRatePerMs);
            long resetAt = nowMs + retryAfter;
            return RateLimitResult.rejected((long) Math.floor(tokens), resetAt, retryAfter);
        } finally {
            lock.unlock();
        }
    }

    public RateLimitResult tryConsume(int cost) {
        return tryConsume(cost, System.currentTimeMillis());
    }

    private void refill(long nowMs) {
        if (nowMs <= lastRefillMs) return;
        long elapsed = nowMs - lastRefillMs;
        tokens = Math.min(capacity, tokens + elapsed * refillRatePerMs);
        lastRefillMs = nowMs;
    }

    public long capacity() { return capacity; }
    public double refillRatePerSecond() { return refillRatePerMs * 1000.0; }
}
