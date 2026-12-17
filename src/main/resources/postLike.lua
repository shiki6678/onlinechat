-- KEYS: like:users:{postId}, like:count:{postId}, like:ver:{postId}
-- ARGV: userId, status (1 点赞 / 0 取消)
-- 返回 {delta, count, version}，同一用户重复请求沿用原版本，允许重试落库。
local user, status = ARGV[1], ARGV[2]
if not user or (status ~= '1' and status ~= '0') then
    return redis.error_reply('invalid like arguments')
end

local current = redis.call('SISMEMBER', KEYS[1], user)
local delta = tonumber(status) - current
if delta == 0 then
    local version = redis.call('HGET', KEYS[3], user) or '0'
    return {0, redis.call('SCARD', KEYS[1]), tonumber(version)}
end

local version = redis.call('HINCRBY', KEYS[3], user, 1)
if delta == 1 then
    redis.call('SADD', KEYS[1], user)
else
    redis.call('SREM', KEYS[1], user)
end
local count = redis.call('SCARD', KEYS[1])
redis.call('SET', KEYS[2], count)
return {delta, count, version}
