package com.ratelimiter.benchmarks;

import com.ratelimiter.core.algorithm.TokenBucket;
import com.ratelimiter.core.model.RateLimitResult;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import java.util.concurrent.TimeUnit;

@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
@State(Scope.Thread)
public class TokenBucketEvaluation {

    private TokenBucket bucket;

    @Setup
    public void setup() {
        bucket = new TokenBucket(1_000_000, 50_000, System.currentTimeMillis());
    }

    @Benchmark
    public RateLimitResult measure() {
        return bucket.tryConsume(1, System.currentTimeMillis());
    }
}
