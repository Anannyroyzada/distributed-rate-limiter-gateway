package com.ratelimiter.benchmarks;

import com.ratelimiter.core.key.KeyBuilder;
import com.ratelimiter.core.model.Algorithm;
// use fully qualified com.ratelimiter.core.model.Scope
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
@State(Scope.Thread)
public class KeyBuilderBenchmark {

    @Benchmark
    public String measure() {
        return KeyBuilder.build(Algorithm.TOKEN_BUCKET,
                List.of(com.ratelimiter.core.model.Scope.PER_API_KEY, com.ratelimiter.core.model.Scope.PER_TENANT),
                Map.of(com.ratelimiter.core.model.Scope.PER_API_KEY, "secret-key", com.ratelimiter.core.model.Scope.PER_TENANT, "tenant-42"),
                "orders-api");
    }
}
