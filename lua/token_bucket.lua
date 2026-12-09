-- Token bucket (atomic). KEYS[1] = bucket key. ARGV = [capacity, refillRatePerSec, cost, nowMsHint]
-- Returns {allowed(0/1), remaining, resetAtMs, retryAfterMs}
-- Uses Redis TIME for server clock.
local key = KEYS[1]
local capacity = tonumber(ARGV[1])
local refillRate = tonumber(ARGV[2])   -- tokens per second
local cost = tonumber(ARGV[3])

-- server time
local t = redis.call('TIME')
local nowMs = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)

local data = redis.call('HMGET', key, 'tokens', 'lastRefillMs')
local tokens = tonumber(data[1])
local lastRefill = tonumber(data[2])
if tokens == nil then
    tokens = capacity
    lastRefill = nowMs
end

-- refill
if nowMs > lastRefill then
    local elapsed = (nowMs - lastRefill) / 1000.0
    tokens = math.min(capacity, tokens + elapsed * refillRate)
    lastRefill = nowMs
end

local allowed = 0
local remaining = tokens
local retryAfterMs = 0
local resetAtMs = nowMs

if tokens >= cost then
    tokens = tokens - cost
    allowed = 1
    remaining = tokens
    -- time to refill to capacity
    local deficit = capacity - tokens
    resetAtMs = nowMs + math.ceil((deficit / refillRate) * 1000)
else
    local deficit = cost - tokens
    retryAfterMs = math.ceil((deficit / refillRate) * 1000)
    resetAtMs = nowMs + retryAfterMs
    remaining = tokens
end

redis.call('HMSET', key, 'tokens', tokens, 'lastRefillMs', lastRefill)
-- TTL
local ttl = math.ceil((capacity / refillRate) * 2) + 60
redis.call('EXPIRE', key, ttl)

return {allowed, math.floor(remaining), resetAtMs, retryAfterMs}
