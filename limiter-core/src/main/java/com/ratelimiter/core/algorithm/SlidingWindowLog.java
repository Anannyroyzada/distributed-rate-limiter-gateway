package com.ratelimiter.core.algorithm;

import com.ratelimiter.core.model.RateLimitResult;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * In-memory sliding window log.
 *
 * <p>Complexity: O(n) worst case per decision where n = entries evicted; amortized O(1).
 * Memory: O(requests in window).
 */
public final class SlidingWindowLog {

    private final long windowMs;
    private final long maxRequests;
    private final ReentrantLock lock = new ReentrantLock();
    private final Deque<Long> timestamps = new ArrayDeque<>();
    private final Set<String> seenRequestIds = new HashSet<>();

    public SlidingWindowLog(long windowMs, long maxRequests) {
        if (windowMs <= 0) throw new IllegalArgumentException("windowMs must be > 0");
        if (maxRequests <= 0) throw new IllegalArgumentException("maxRequests must be > 0");
        this.windowMs = windowMs;
        this.maxRequests = maxRequests;
    }

    public RateLimitResult tryAcquire(long nowMs) {
        return tryAcquire(nowMs, null);
    }

    public RateLimitResult tryAcquire(long nowMs, String requestId) {
        lock.lock();
        try {
            long cutoff = nowMs - windowMs;
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            // dedup: if requestId already seen, treat as already counted (idempotent)
            boolean alreadyCounted = requestId != null && seenRequestIds.contains(requestId);
            long count = timestamps.size();
            if (alreadyCounted) {
                long resetAt = timestamps.isEmpty() ? nowMs + windowMs : timestamps.peekFirst() + windowMs;
                long remaining = Math.max(0, maxRequests - count);
                return RateLimitResult.allowed(remaining, resetAt);
            }
            if (count < maxRequests) {
                timestamps.addLast(nowMs);
                if (requestId != null) seenRequestIds.add(requestId);
                long remaining = maxRequests - count - 1;
                long resetAt = timestamps.peekFirst() + windowMs;
                return RateLimitResult.allowed(remaining, resetAt);
            }
            long resetAt = timestamps.peekFirst() + windowMs;
            long retryAfter = Math.max(0, resetAt - nowMs);
            long remaining = 0;
            return RateLimitResult.rejected(remaining, resetAt, retryAfter);
        } finally {
            lock.unlock();
        }
    }
}
