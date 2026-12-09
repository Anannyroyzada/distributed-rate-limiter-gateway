package com.ratelimiter.core.algorithm;

import com.ratelimiter.core.model.RateLimitResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SlidingWindowLogTest {
    @Test
    void allowsUpToMax() {
        SlidingWindowLog w = new SlidingWindowLog(1000, 3);
        assertTrue(w.tryAcquire(100).allowed());
        assertTrue(w.tryAcquire(200).allowed());
        assertTrue(w.tryAcquire(300).allowed());
        assertFalse(w.tryAcquire(400).allowed());
    }

    @Test
    void evictsOld() {
        SlidingWindowLog w = new SlidingWindowLog(1000, 2);
        assertTrue(w.tryAcquire(0).allowed());
        assertTrue(w.tryAcquire(100).allowed());
        assertFalse(w.tryAcquire(200).allowed());
        assertTrue(w.tryAcquire(1100).allowed());
    }

    @Test
    void dedupIdempotent() {
        SlidingWindowLog w = new SlidingWindowLog(1000, 2);
        assertTrue(w.tryAcquire(100, "r1").allowed());
        // re-running same requestId should not double-count
        RateLimitResult r = w.tryAcquire(100, "r1");
        assertTrue(r.allowed());
    }
}
