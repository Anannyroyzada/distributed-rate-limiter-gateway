package com.ratelimiter.gateway.limiter;

import com.ratelimiter.core.key.KeyBuilder;
import com.ratelimiter.core.model.Algorithm;
import com.ratelimiter.core.model.RateLimitResult;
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

@Service
public class RedisLimiter {

    private final ReactiveRedisTemplate<String, String> redisTemplate;
    private final RedisScript<List> tokenBucketScript;
    private final RedisScript<List> slidingWindowScript;

    public RedisLimiter(ReactiveRedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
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
        return redisTemplate.execute(tokenBucketScript, keys, args)
                .next()
                .map(this::parseResult)
                .timeout(REDIS_TIMEOUT);
    }

    public Mono<RateLimitResult> slidingWindow(String key, long windowMs, long maxRequests, String requestId) {
        List<String> keys = List.of(key);
        String rid = requestId == null ? "" : requestId;
        List<String> args = List.of(String.valueOf(windowMs), String.valueOf(maxRequests), "0", rid);
        return redisTemplate.execute(slidingWindowScript, keys, args)
                .next()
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
