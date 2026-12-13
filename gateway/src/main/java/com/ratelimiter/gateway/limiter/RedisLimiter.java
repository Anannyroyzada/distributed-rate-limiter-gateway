package com.ratelimiter.gateway.limiter;

import com.ratelimiter.core.key.KeyBuilder;
import com.ratelimiter.core.model.Algorithm;
import com.ratelimiter.core.model.RateLimitResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class RedisLimiter {

    private final ReactiveRedisTemplate<String, String> redisTemplate;
    private final RedisScript<List> tokenBucketScript;
    private final RedisScript<List> slidingWindowScript;
    /**
     * Resolved once. Looking a meter up goes through the registry's shared lock,
     * which is exactly the kind of per-request contention this class must avoid
     * on the hot path (and the lookup must not sit inside the timed span).
     */
    private final Timer scriptLatency;
    private final Counter scriptErrors;

    public RedisLimiter(ReactiveRedisTemplate<String, String> redisTemplate, MeterRegistry meterRegistry) {
        this.redisTemplate = redisTemplate;
        this.scriptLatency = meterRegistry.timer("redis.script.latency");
        this.scriptErrors = meterRegistry.counter("redis.script.error");
        this.tokenBucketScript = loadScript("lua/token_bucket.lua");
        this.slidingWindowScript = loadScript("lua/sliding_window.lua");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private RedisScript<List> loadScript(String path) {
        try {
            ClassPathResource res = new ClassPathResource(path);
            String src = new String(res.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            DefaultRedisScript<List> script = new DefaultRedisScript<>();
            script.setScriptText(src);
            script.setResultType(List.class);
            return script;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load lua script: " + path, e);
        }
    }

    /**
     * Upper bound for a single limiter round-trip. Kept well above normal Redis
     * latency (sub-millisecond) but low enough that fail-open stays fast during a
     * Redis partition; the p99 budget is 1.8 ms.
     */
    private static final Duration REDIS_TIMEOUT = Duration.ofMillis(250);

    public Mono<RateLimitResult> tokenBucket(String key, long capacity, double refillRate, int cost) {
        List<String> keys = List.of(key);
        List<String> args = List.of(String.valueOf(capacity), String.valueOf(refillRate), String.valueOf(cost), "0");
        return timed(tokenBucketScript, keys, args);
    }

    public Mono<RateLimitResult> slidingWindow(String key, long windowMs, long maxRequests, String requestId) {
        List<String> keys = List.of(key);
        String rid = requestId == null ? "" : requestId;
        List<String> args = List.of(String.valueOf(windowMs), String.valueOf(maxRequests), "0", rid);
        return timed(slidingWindowScript, keys, args);
    }

    /**
     * Executes one script and records how long the Redis round-trip itself takes,
     * separately from the surrounding limiter logic. Used to tell network/Redis
     * latency apart from gateway-side overhead when tuning the budget.
     */
    private Mono<RateLimitResult> timed(RedisScript<List> script, List<String> keys, List<String> args) {
        return Mono.defer(() -> {
            long start = System.nanoTime();
            return redisTemplate.execute(script, keys, args)
                    .next()
                    .doOnSuccess(v -> scriptLatency.record(System.nanoTime() - start, TimeUnit.NANOSECONDS))
                    .doOnError(e -> scriptErrors.increment());
        })
                .map(this::parseResult)
                .timeout(REDIS_TIMEOUT);
    }

    private RateLimitResult parseResult(Object raw) {
        if (!(raw instanceof List<?> list) || list.size() < 4) {
            throw new IllegalStateException("Unexpected redis script result: " + raw);
        }
        boolean allowed = toLong(list.get(0)) == 1L;
        long remaining = toLong(list.get(1));
        long resetAt = toLong(list.get(2));
        long retryAfter = toLong(list.get(3));
        if (allowed) return RateLimitResult.allowed(remaining, resetAt);
        return RateLimitResult.rejected(remaining, resetAt, retryAfter);
    }

    private long toLong(Object o) {
        if (o == null) return 0L;
        if (o instanceof Number n) return n.longValue();
        return Long.parseLong(o.toString());
    }
}
