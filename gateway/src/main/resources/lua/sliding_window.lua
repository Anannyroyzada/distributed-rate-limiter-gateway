-- Sliding window log (atomic). KEYS[1] = zset key. ARGV = [windowMs, maxRequests, nowMsHint, requestId]
-- Returns {allowed(0/1), remaining, resetAtMs, retryAfterMs}
-- Uses Redis TIME. Dedups by requestId.
local key = KEYS[1]
local windowMs = tonumber(ARGV[1])
local maxRequests = tonumber(ARGV[2])
local requestId = ARGV[4]

local t = redis.call('TIME')
local nowMs = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)

-- evict old
local cutoff = nowMs - windowMs
redis.call('ZREMRANGEBYSCORE', key, '-inf', cutoff)

-- dedup check
local already = 0
if requestId ~= nil and requestId ~= '' then
    local score = redis.call('ZSCORE', key, requestId)
    -- Redis returns false (not nil) for a missing bulk reply in Lua.
    if score then
        already = 1
    end
end

local count = redis.call('ZCARD', key)

if already == 1 then
    -- already counted; allow, compute remaining
    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
    local resetAt = nowMs + windowMs
    if oldest and #oldest >= 2 then
        resetAt = tonumber(oldest[2]) + windowMs
    end
    local remaining = maxRequests - count
    if remaining < 0 then remaining = 0 end
    return {1, remaining, resetAt, 0}
end

if count < maxRequests then
    -- add entry; member = requestId or unique
    local member = requestId
    if member == nil or member == '' then
        member = tostring(nowMs) .. ':' .. tostring(math.random(1, 1000000))
    end
    redis.call('ZADD', key, nowMs, member)
    count = count + 1
    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
    local resetAt = nowMs + windowMs
    if oldest and #oldest >= 2 then
        resetAt = tonumber(oldest[2]) + windowMs
    end
    local remaining = maxRequests - count
    if remaining < 0 then remaining = 0 end
    -- TTL
    redis.call('PEXPIRE', key, windowMs + 60000)
    return {1, remaining, resetAt, 0}
else
    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
    local resetAt = nowMs + windowMs
    if oldest and #oldest >= 2 then
        resetAt = tonumber(oldest[2]) + windowMs
    end
    local retryAfter = resetAt - nowMs
    if retryAfter < 0 then retryAfter = 0 end
    redis.call('PEXPIRE', key, windowMs + 60000)
    return {0, 0, resetAt, retryAfter}
end
