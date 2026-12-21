-- 单实例 Redis。KEYS: 吧粉丝集合、用户关注吧集合、吧内用户关系版本。
-- ARGV: userId, barId, status, MySQL status, MySQL version
local user, bar, status = ARGV[1], ARGV[2], tonumber(ARGV[3])
local dbStatus, dbVersion = tonumber(ARGV[4]), tonumber(ARGV[5])
if not user or not bar or (status ~= 0 and status ~= 1) or not dbVersion or not dbStatus then
    return redis.error_reply('invalid bar follow arguments')
end
local current = redis.call('SISMEMBER', KEYS[1], user)
redis.call('SCARD', KEYS[2])
local version = tonumber(redis.call('HGET', KEYS[3], user) or '0')
if not version or version < 0 then return redis.error_reply('invalid bar follow version') end
-- 冷启动或缓存丢失时用持久化快照起步；不得覆盖尚在写库的更高版本。
if dbVersion >= version then
    current, version = dbStatus, dbVersion
end
local delta = status - current
if delta ~= 0 then version = version + 1 end
if version > 0 then redis.call('HSET', KEYS[3], user, version) end
if status == 1 then
    redis.call('SADD', KEYS[1], user)
    redis.call('SADD', KEYS[2], bar)
else
    redis.call('SREM', KEYS[1], user)
    redis.call('SREM', KEYS[2], bar)
end
return {delta, version}
