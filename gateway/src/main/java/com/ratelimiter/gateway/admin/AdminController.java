package com.ratelimiter.gateway.admin;

import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/ratelimit")
public class AdminController {

    private final RouteLocator routeLocator;
    private final ReactiveRedisTemplate<String, String> redisTemplate;

    public AdminController(RouteLocator routeLocator, ReactiveRedisTemplate<String, String> redisTemplate) {
        this.routeLocator = routeLocator;
        this.redisTemplate = redisTemplate;
    }

    @GetMapping("/config")
    public Mono<ResponseEntity<Map<String, Object>>> getConfig() {
        return routeLocator.getRoutes()
                .map(Route::getId)
                .collectList()
                .map(ids -> ResponseEntity.ok(Map.of("routes", ids)));
    }

    @DeleteMapping("/buckets/{key}")
    public Mono<ResponseEntity<Map<String, Object>>> resetBucket(@PathVariable String key) {
        return redisTemplate.delete(key)
                .map(n -> ResponseEntity.ok(Map.of("deleted", n)));
    }
}
