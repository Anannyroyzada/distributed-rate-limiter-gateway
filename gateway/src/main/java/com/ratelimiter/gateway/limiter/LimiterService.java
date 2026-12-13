package com.ratelimiter.gateway.limiter;

import com.ratelimiter.core.key.KeyBuilder;
import com.ratelimiter.core.model.Algorithm;
import com.ratelimiter.core.model.RateLimitConfig;
import com.ratelimiter.core.model.RateLimitResult;
import com.ratelimiter.core.model.Scope;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.reactor.bulkhead.operator.BulkheadOperator;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LimiterService {

    private final RedisLimiter redisLimiter;
    private final MeterRegistry meterRegistry;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final ConcurrentHashMap<String, RouteMetrics> metricsByRoute = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> scopeTags = new ConcurrentHashMap<>();

    public LimiterService(RedisLimiter redisLimiter,
                          MeterRegistry meterRegistry,
                          CircuitBreakerRegistry circuitBreakerRegistry,
                          BulkheadRegistry bulkheadRegistry) {
        this.redisLimiter = redisLimiter;
        this.meterRegistry = meterRegistry;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker("redisRateLimiter");
        this.bulkhead = bulkheadRegistry.bulkhead("redisRateLimiter");
        // gauge for circuit state
        io.micrometer.core.instrument.Gauge.builder("ratelimit.circuit.state", circuitBreaker,
                        cb -> switch (cb.getState()) {
                            case CLOSED -> 0.0;
                            case OPEN -> 1.0;
                            case HALF_OPEN -> 2.0;
                            default -> -1.0;
                        })
                .tag("name", "redisRateLimiter")
                .register(meterRegistry);
    }

    public CircuitBreaker getCircuitBreaker() { return circuitBreaker; }

    public record DecisionContext(String routeId, String clientIp, String apiKey, String tenantId, String requestId) {}

    public Mono<RateLimitResult> decide(RateLimitConfig config, DecisionContext ctx) {
        Timer.Sample sample = Timer.start(meterRegistry);
        String key = buildKey(config, ctx);
        RouteMetrics metrics = metricsFor(config);
        Mono<RateLimitResult> redisCall = (config.algorithm() == Algorithm.TOKEN_BUCKET)
                ? redisLimiter.tokenBucket(key, config.capacity(), config.refillRate(), config.cost())
                : redisLimiter.slidingWindow(key, config.windowMs(), config.maxRequests(),
                        ctx.requestId() == null ? "" : ctx.requestId());

        Mono<RateLimitResult> guarded = redisCall
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .transformDeferred(BulkheadOperator.of(bulkhead));

        return guarded
                .doOnSuccess(r -> {
                    sample.stop(metrics.latency());
                    metrics.record(r.allowed());
                    metrics.remaining().record(r.remaining());
                })
                .doOnError(e -> {
                    sample.stop(metrics.latency());
                    metrics.error().increment();
                });
    }

    /**
     * Meters are resolved once per (route, algorithm, scope) and reused.
     *
     * <p>Building and registering a meter on every request takes the meter
     * registry's shared lock once per call; at tens of thousands of requests per
     * second that lock becomes the serialization point for the whole limiter
     * path. Config values are fixed per route, so the lookup is cached.</p>
     */
    private RouteMetrics metricsFor(RateLimitConfig config) {
        return metricsByRoute.computeIfAbsent(
                config.routeId() + '|' + config.algorithm().name() + '|' + scopeTag(config),
                k -> new RouteMetrics(
                        meterRegistry.timer("ratelimit.latency",
                                "route", config.routeId(),
                                "algorithm", config.algorithm().name(),
                                "scope", scopeTag(config)),
                        meterRegistry.counter("ratelimit.requests.total",
                                "route", config.routeId(),
                                "algorithm", config.algorithm().name(),
                                "scope", scopeTag(config),
                                "result", "allowed"),
                        meterRegistry.counter("ratelimit.requests.total",
                                "route", config.routeId(),
                                "algorithm", config.algorithm().name(),
                                "scope", scopeTag(config),
                                "result", "rejected"),
                        meterRegistry.counter("ratelimit.requests.total",
                                "route", config.routeId(),
                                "algorithm", config.algorithm().name(),
                                "scope", scopeTag(config),
                                "result", "error"),
                        DistributionSummary.builder("ratelimit.remaining")
                                .tag("route", config.routeId())
                                .tag("algorithm", config.algorithm().name())
                                .register(meterRegistry)));
    }

    /** Tag set is derived from config, so it is computed once per key too. */
    private String scopeTag(RateLimitConfig config) {
        return scopeTags.computeIfAbsent(config.routeId() + '|' + config.algorithm().name(),
                k -> config.scopes().stream().map(Enum::name).sorted()
                        .collect(java.util.stream.Collectors.joining("+")));
    }

    /**
     * Result-tagged counters: {@code increment(String... tags)} would allocate a
     * tag array on every call, so the three outcomes are held separately.
     */
    private record RouteMetrics(Timer latency, Counter allowed, Counter rejected, Counter error,
                                DistributionSummary remaining) {
        void record(boolean isAllowed) {
            (isAllowed ? allowed : rejected).increment();
        }
    }

    private String buildKey(RateLimitConfig config, DecisionContext ctx) {
        Map<Scope, String> ids = new HashMap<>();
        for (Scope s : config.scopes()) {
            switch (s) {
                case GLOBAL -> ids.put(s, "global");
                case PER_IP -> ids.put(s, ctx.clientIp() == null ? "unknown" : ctx.clientIp());
                case PER_API_KEY -> ids.put(s, ctx.apiKey() == null ? "anonymous" : ctx.apiKey());
                case PER_TENANT -> ids.put(s, ctx.tenantId() == null ? "anonymous" : ctx.tenantId());
            }
        }
        return KeyBuilder.build(config.algorithm(), config.scopes(), ids, config.routeId());
    }
}
