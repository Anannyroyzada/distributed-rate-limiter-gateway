package com.ratelimiter.core.model;

/**
 * Limit scope. Scopes compose (e.g. per-tenant + per-route).
 */
public enum Scope {
    GLOBAL,
    PER_IP,
    PER_API_KEY,
    PER_TENANT
}
