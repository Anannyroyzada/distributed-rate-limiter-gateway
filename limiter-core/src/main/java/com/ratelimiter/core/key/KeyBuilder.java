package com.ratelimiter.core.key;

import com.ratelimiter.core.model.Algorithm;
import com.ratelimiter.core.model.Scope;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Builds Redis keys for rate-limit buckets.
 *
 * <p>Format: {@code rl:{algorithm}:{scopes}:{identifiers}:{route}}.
 * API keys are hashed with SHA-256 before being placed in a key.
 *
 * <p>Complexity: O(s) where s = number of scopes. Thread-safe (stateless).
 */
public final class KeyBuilder {

    private KeyBuilder() {}

    public static String algorithmCode(Algorithm algorithm) {
        return switch (algorithm) {
            case TOKEN_BUCKET -> "tb";
            case SLIDING_WINDOW -> "sw";
        };
    }

    public static String scopeCode(Scope scope) {
        return switch (scope) {
            case GLOBAL -> "global";
            case PER_IP -> "ip";
            case PER_API_KEY -> "apikey";
            case PER_TENANT -> "tenant";
        };
    }

    public static String hashApiKey(String rawApiKey) {
        if (rawApiKey == null) throw new IllegalArgumentException("rawApiKey null");
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawApiKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Builds a Redis key from the given components.
     *
     * @param algorithm  selected algorithm
     * @param scopes     composable scopes (non-empty)
     * @param identifiers map from scope to its raw identifier value (api keys may be raw; hashed here)
     * @param routeId    route id
     */
    public static String build(Algorithm algorithm, List<Scope> scopes, Map<Scope, String> identifiers, String routeId) {
        if (scopes == null || scopes.isEmpty()) throw new IllegalArgumentException("scopes empty");
        if (identifiers == null) throw new IllegalArgumentException("identifiers null");
        if (routeId == null || routeId.isBlank()) throw new IllegalArgumentException("routeId blank");

        String scopeSegment = scopes.stream()
                .map(KeyBuilder::scopeCode)
                .sorted()
                .collect(Collectors.joining("+"));

        String idSegment = scopes.stream()
                .sorted()
                .map(s -> {
                    String raw = identifiers.getOrDefault(s, "");
                    if (s == Scope.PER_API_KEY) raw = hashApiKey(raw);
                    // sanitize colons
                    return raw.replace(":", "_");
                })
                .collect(Collectors.joining("+"));

        if (scopes.contains(Scope.GLOBAL)) {
            idSegment = "global";
        }

        return "rl:" + algorithmCode(algorithm) + ":" + scopeSegment + ":" + idSegment + ":" + routeId;
    }
}
