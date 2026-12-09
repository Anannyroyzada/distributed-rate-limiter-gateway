package com.ratelimiter.core.model;

/**
 * Supported rate-limiting algorithms. Selectable per route.
 */
public enum Algorithm {
    TOKEN_BUCKET,
    SLIDING_WINDOW
}
