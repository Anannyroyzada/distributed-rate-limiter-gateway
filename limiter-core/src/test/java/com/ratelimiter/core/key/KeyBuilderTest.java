package com.ratelimiter.core.key;

import com.ratelimiter.core.model.Algorithm;
import com.ratelimiter.core.model.Scope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KeyBuilderTest {
    @Test
    void buildsIpKey() {
        String k = KeyBuilder.build(Algorithm.TOKEN_BUCKET, List.of(Scope.PER_IP),
                Map.of(Scope.PER_IP, "1.2.3.4"), "orders-api");
        assertEquals("rl:tb:ip:1.2.3.4:orders-api", k);
    }

    @Test
    void hashesApiKey() {
        String k = KeyBuilder.build(Algorithm.TOKEN_BUCKET, List.of(Scope.PER_API_KEY),
                Map.of(Scope.PER_API_KEY, "secret"), "orders-api");
        assertTrue(k.startsWith("rl:tb:apikey:"));
        assertFalse(k.contains("secret"));
    }
}
