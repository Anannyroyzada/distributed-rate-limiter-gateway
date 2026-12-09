package com.ratelimiter.core.algorithm;

import com.ratelimiter.core.model.RateLimitResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TokenBucketTest {
    @Test
    void allowsUntilCapacity() {
        TokenBucket b = new TokenBucket(5, 10, 0);
        for (int i = 0; i < 5; i++) {
            assertTrue(b.tryConsume(1, 0).allowed());
        }
        assertFalse(b.tryConsume(1, 0).allowed());
    }

    @Test
    void refillsOverTime() {
        TokenBucket b = new TokenBucket(5, 10, 0); // 10/sec
        b.tryConsume(5, 0);
        // after 500ms, 5 tokens refill
        RateLimitResult r = b.tryConsume(3, 500);
        assertTrue(r.allowed());
    }

    @Test
    void costConsumption() {
        TokenBucket b = new TokenBucket(10, 10, 0);
        RateLimitResult r = b.tryConsume(3, 0);
        assertTrue(r.allowed());
        assertEquals(7, r.remaining());
    }
}
