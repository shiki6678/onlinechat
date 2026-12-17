-- KEYS[1] = like:users:{targetId}
-- KEYS[2] = like:count:{targetId}
-- KEYS[3] = like:ver:{targetId}
-- ARGV[1] = userId
-- ARGV[2] = status ("1" 点赞 / "0" 取消)
-- 返回 {delta, count, version}

local cur = redis.call('SISMEMBER', KEYS[1], ARGV[1])
local cnt = tonumber(redis.call('GET', KEYS[2]) or '0')

if ARGV[2] == '1' then
    if cur == 1 then
        return {0, cnt, 0}                    -- 已赞，no-op，不递增 version
    end
    redis.call('SADD', KEYS[1], ARGV[1])
    cnt = redis.call('INCR', KEYS[2])
    local ver = redis.call('HINCRBY', KEYS[3], ARGV[1], 1)
    return {1, cnt, ver}
else
    if cur == 0 then
        return {0, cnt, 0}                    -- 未赞，no-op，不递增 version
    end
    redis.call('SREM', KEYS[1], ARGV[1])
    cnt = redis.call('DECR', KEYS[2])
    if cnt < 0 then
        redis.call('SET', KEYS[2], 0)
        cnt = 0
    end
    local ver = redis.call('HINCRBY', KEYS[3], ARGV[1], 1)
    return {-1, cnt, ver}
end