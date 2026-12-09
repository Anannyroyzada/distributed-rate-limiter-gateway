package com.ratelimiter.gateway.integration;

import com.ratelimiter.gateway.limiter.RedisLimiter;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;
import reactor.test.StepVerifier;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RedisLimiterIntegrationTest {

    static GenericContainer<?> redis;
    static boolean started = false;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        if (DockerClientFactory.instance().isDockerAvailable()) {
            if (redis == null) {
                redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
                        .withExposedPorts(6379);
            }
            if (!started) {
                redis.start();
                started = true;
            }
            r.add("spring.data.redis.host", redis::getHost);
            r.add("spring.data.redis.port", redis::getFirstMappedPort);
        } else {
            r.add("spring.data.redis.host", () -> "localhost");
            r.add("spring.data.redis.port", () -> 6379);
        }
    }

    @BeforeAll
    static void checkDocker() {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker not available; skipping integration tests");
    }

    @Autowired
    RedisLimiter redisLimiter;

    @Test
    void tokenBucketAtomicity() throws Exception {
        int threads = 64;
        int capacity = 100;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger allowed = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try { start.await(); } catch (InterruptedException ignored) {}
                redisLimiter.tokenBucket("rl:test:tb", capacity, 1, 1)
                        .doOnNext(res -> { if (res.allowed()) allowed.incrementAndGet(); })
                        .block();
                done.countDown();
            });
        }
        start.countDown();
        done.await();
        pool.shutdown();
        assertThat(allowed.get()).isEqualTo(64);
    }

    @Test
    void slidingWindowLimit() {
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw", 60000, 3, "r1"))
                .expectNextMatches(r -> r.allowed() && r.remaining() == 2)
                .verifyComplete();
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw", 60000, 3, "r2"))
                .expectNextMatches(r -> r.allowed())
                .verifyComplete();
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw", 60000, 3, "r3"))
                .expectNextMatches(r -> r.allowed())
                .verifyComplete();
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw", 60000, 3, "r4"))
                .expectNextMatches(r -> !r.allowed())
                .verifyComplete();
    }

    @Test
    void dedupIdempotent() {
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw2", 60000, 2, "dup"))
                .expectNextMatches(r -> r.allowed())
                .verifyComplete();
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw2", 60000, 2, "dup"))
                .expectNextMatches(r -> r.allowed())
                .verifyComplete();
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw2", 60000, 2, "distinct"))
                .expectNextMatches(r -> r.allowed())
                .verifyComplete();
        StepVerifier.create(redisLimiter.slidingWindow("rl:test:sw2", 60000, 2, "distinct2"))
                .expectNextMatches(r -> !r.allowed())
                .verifyComplete();
    }
}
