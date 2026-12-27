package org.example.onlinechat.bar.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.onlinechat.bar.mapper.BarBlacklistMapper;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;

@Service
@Slf4j
@RequiredArgsConstructor
public class BarAccessService {
    private final BarBlacklistMapper blacklist;
    private final StringRedisTemplate redis;

    public static LambdaQueryWrapper<Bar> visibleBars(LoginUser viewer) {
        var bars = new LambdaQueryWrapper<Bar>().eq(Bar::getStatus, 1);
        if (viewer != null && viewer.userId() != null) {
            bars.notExists("SELECT 1 FROM bar_blacklist x WHERE x.bar_id=bar.bar_id AND x.user_id={0} AND x.status=0", viewer.userId());
        }
        return bars;
    }

    private String key(int barId, int userId) {
        return RedisCommonString.BAR_BLACKLIST.taggedKey(barId) + ":" + userId;
    }

    // 游客沿用公开内容规则。只缓存拒绝结果，缓存失效或 Redis 不可用时回查 MySQL。
    public void requireRead(int barId, LoginUser viewer) {
        if (viewer == null || viewer.userId() == null) return;
        String key = key(barId, viewer.userId());
        try {
            if (Boolean.TRUE.equals(redis.hasKey(key))) throw new BusinessException(ErrorCode.BAR_ACCESS_DENIED);
        } catch (DataAccessException ex) {
            log.warn("读取吧黑名单缓存失败，回查数据库", ex);
        }
        if (Integer.valueOf(0).equals(blacklist.status(barId, viewer.userId()))) {
            cache(key, true);
            throw new BusinessException(ErrorCode.BAR_ACCESS_DENIED);
        }
    }

    // 写请求在取得吧共享锁后使用当前读，避免读到事务开始时的旧快照。
    public void requireWrite(int barId, int userId) {
        if (Integer.valueOf(0).equals(blacklist.currentStatus(barId, userId))) {
            throw new BusinessException(ErrorCode.BAR_ACCESS_DENIED);
        }
    }

    public void refreshAfterCommit(int barId, int userId, boolean blocked) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cache(key(barId, userId), blocked);
            }
        });
    }

    private void cache(String key, boolean blocked) {
        try {
            if (blocked) redis.opsForValue().set(key, "1", Duration.ofMinutes(1));
            else redis.delete(key);
        } catch (DataAccessException ex) {
            log.warn("同步吧黑名单缓存失败，将由数据库和短期过期时间兜底", ex);
        }
    }
}
