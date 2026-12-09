package com.ratelimiter.gateway.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Validated
@ConfigurationProperties(prefix = "ratelimiter")
public record RateLimiterProperties(
        Redis redis,
        List<String> trustedProxies,
        Admin admin
) {
    public record Redis(boolean tls) {}
    public record Admin(@Min(1) int rateLimitPerIp) {
        public Admin {
            if (rateLimitPerIp <= 0) rateLimitPerIp = 10;
        }
    }

    public RateLimiterProperties {
        if (trustedProxies == null) trustedProxies = List.of("127.0.0.1/32");
        if (redis == null) redis = new Redis(false);
        if (admin == null) admin = new Admin(10);
    }
}
