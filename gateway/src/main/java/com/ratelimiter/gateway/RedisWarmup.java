package com.ratelimiter.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Opens the Redis connection eagerly at startup.
 *
 * <p>The limiter budget is tight (250 ms) so that fail-open/fail-closed decide
 * fast during a partition. On the very first request after boot the call also
 * pays DNS + TCP connect (visible when running in Docker), which can exceed
 * that budget and would wrongly report a 503. Warming the connection here
 * moves that one-off cost to startup, where it is harmless.</p>
 */
@Configuration
class RedisWarmup {

    private static final Logger log = LoggerFactory.getLogger(RedisWarmup.class);

    @Bean
    ApplicationRunner warmupRedis(ReactiveRedisTemplate<String, String> redisTemplate) {
        return args -> {
            long start = System.nanoTime();
            // execute(...) owns the connection lifecycle (opens then releases it).
            redisTemplate.<String>execute(connection -> connection.ping())
                    .next()
                    .doOnNext(pong -> log.info("Redis warmed up in {} ms (pong={})",
                            Duration.ofNanos(System.nanoTime() - start).toMillis(), pong))
                    .onErrorResume(err -> {
                        log.warn("Redis warm-up failed: {} - requests will use the failure policy until it recovers",
                                err.toString());
                        return Mono.empty();
                    })
                    .block(Duration.ofSeconds(10));
        };
    }
}
