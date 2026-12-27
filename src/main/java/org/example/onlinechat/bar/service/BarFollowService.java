package org.example.onlinechat.bar.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.mapper.BarFollowMapper;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Service
@RequiredArgsConstructor
public class BarFollowService {
    private final StringRedisTemplate redis;
    private final BarFollowMapper mapper;
    private final BarAccessService access;

    private static final DefaultRedisScript<List> FOLLOW = new DefaultRedisScript<>();
    static {
        FOLLOW.setLocation(new ClassPathResource("barFollow.lua"));
        FOLLOW.setResultType(List.class);
    }

    // 仅清理本次未提交的新吧，不能删除用户关注的其他吧。
    private static final DefaultRedisScript<Long> ROLLBACK_OWNER = new DefaultRedisScript<>("""
        redis.call('SREM', KEYS[1], ARGV[1])
        redis.call('SREM', KEYS[2], ARGV[2])
        return redis.call('HDEL', KEYS[3], ARGV[1])
        """, Long.class);

    // 查询时对吧记录加共享锁，避免校验通过后、关注关系落库前吧被屏蔽。
    @Transactional
    public void setFollow(Integer barId, boolean follow, LoginUser viewer) {
        if (viewer == null || viewer.userId() == null) throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        int userId = viewer.userId();
        if (barId == null || barId <= 0 || userId <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);

        var context = mapper.context(barId, userId);
        if (context == null) throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        if (!Integer.valueOf(1).equals(context.userStatus())) throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        if (!follow && context.ownerId() == userId) throw new BusinessException(ErrorCode.NO_PERMISSION);
        access.requireWrite(barId, userId);
        apply(barId, userId, follow ? 1 : 0, context.status(), context.version());
    }

    void followNewBar(int barId, int ownerId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    redis.execute(ROLLBACK_OWNER, keys(barId, ownerId),
                            Integer.toString(ownerId), Integer.toString(barId));
                }
            }
        });
        apply(barId, ownerId, 1, 0, 0);
    }

    private void apply(int barId, int userId, int status, int dbStatus, long dbVersion) {
        List<?> result = redis.execute(FOLLOW, keys(barId, userId), Integer.toString(userId),
                Integer.toString(barId), Integer.toString(status), Integer.toString(dbStatus), Long.toString(dbVersion));
        if (result == null || result.size() != 2 || !(result.get(0) instanceof Long delta)
                || !(result.get(1) instanceof Long version) || version < dbVersion
                || (delta != 0 && delta != 2 * status - 1)
                || (version == 0 && (delta != 0 || status != 0))) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        // 重复操作也重试落库，允许修复上次 Redis 成功但 MySQL 失败的关系。
        if (version > 0) mapper.upsert(barId, userId, status, version);
    }

    private List<String> keys(int barId, int userId) {
        return List.of(RedisCommonString.BAR_FOLLOWERS_KEY.taggedKey(barId),
                RedisCommonString.USER_FOLLOWED_BARS_KEY.taggedKey(userId),
                RedisCommonString.BAR_FOLLOW_VERSION_KEY.taggedKey(barId));
    }
}
