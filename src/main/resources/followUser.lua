-- 单实例 Redis；KEYS: following:{actor}, followers:{target}, follow:ver:{actor}
-- ARGV: actor, target, status
local actor, target, status = ARGV[1], ARGV[2], ARGV[3]
if not actor or not target or actor == target or (status ~= '0' and status ~= '1') then
    return redis.error_reply('invalid follow arguments')
end
local current = redis.call('SISMEMBER', KEYS[1], target)
redis.call('SCARD', KEYS[2])
local version = tonumber(redis.call('HGET', KEYS[3], target) or '0')
if not version or version < 0 then return redis.error_reply('invalid follow version') end
local delta = tonumber(status) - current
if delta ~= 0 then version = redis.call('HINCRBY', KEYS[3], target, 1) end
if status == '1' then
    redis.call('SADD', KEYS[1], target)
    redis.call('SADD', KEYS[2], actor)
else
    redis.call('SREM', KEYS[1], target)
    redis.call('SREM', KEYS[2], actor)
end
return {delta, version}
