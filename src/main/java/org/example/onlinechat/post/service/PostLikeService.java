package org.example.onlinechat.post.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.notification.service.NotificationService;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.PostLike;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PostLikeService {
    private final StringRedisTemplate stringRedisTemplate;
    private final PostLikeMapper postLikeMapper;
    private final PostMapper postMapper;
    private final TransactionTemplate transactionTemplate;
    private final NotificationService notificationService;
    private final BarAccessService access;

    private static final DefaultRedisScript<List> POST_LIKE_SCRIPT = new DefaultRedisScript<>();
    static {
        POST_LIKE_SCRIPT.setLocation(new ClassPathResource("postLike.lua"));
        POST_LIKE_SCRIPT.setResultType(List.class);
    }

    public void postLike(LoginUser loginUser, Integer postId, Integer status) {
        Integer userId = loginUser == null ? null : loginUser.userId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        }
        if (userId <= 0 || postId == null || postId <= 0 || status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        transactionTemplate.executeWithoutResult(tx -> {
            // 先确认帖子和吧均可访问，锁持有到关系、计数和通知一起提交。
            var target = postMapper.lockLikeablePost(postId);
            if (target == null) {
                throw new BusinessException(ErrorCode.POST_NOT_FOUND);
            }
            access.requireWrite(target.barId(), userId);
            long version = applyLikeToRedis(postId, userId, status);
            // 从未点过赞时首次取消，无需创建空关系。
            if (version > 0) {
                syncLikeToDatabase(postId, userId, status, version, target.authorId());
            }
        });
    }

    private long applyLikeToRedis(Integer postId, Integer userId, int status) {
        List<String> keys = List.of(
                RedisCommonString.USER_LIKE_KEY.taggedKey(postId),
                RedisCommonString.POST_LIKE_KEY.taggedKey(postId),
                RedisCommonString.POST_LIKE_VERSION_KEY.taggedKey(postId),
                RedisCommonString.USER_LIKED_POSTS_KEY.taggedKey(userId));
        List<?> result = stringRedisTemplate.execute(
                POST_LIKE_SCRIPT, keys, userId.toString(), Integer.toString(status), postId.toString());
        if (result == null || result.size() != 3 || !(result.get(0) instanceof Long delta)
                || !(result.get(1) instanceof Long count) || !(result.get(2) instanceof Long version)
                || count < 0 || version < 0 || (delta != 0 && delta != 2 * status - 1)
                || (version == 0 && (delta != 0 || status != 0))) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        return version;
    }

    private void syncLikeToDatabase(Integer postId, Integer userId, int status, long version, Integer authorId) {
        postLikeMapper.initLike(postId, userId);
        PostLike old = postLikeMapper.getLikeForUpdate(postId, userId);
        if (old == null) throw new BusinessException(ErrorCode.UPDATE_FAILED);
        if (old.getVersion() >= version) return;

        // 乱序时可能跳过中间版本，必须按数据库实际状态计算差值。
        int dbDelta = status - old.getStatus();
        if (postLikeMapper.updateLikeStatus(postId, userId, status, version) != 1) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        if (dbDelta == 0) return;
        if (postMapper.updateLikeCount(postId, dbDelta) != 1) {
            throw new BusinessException(ErrorCode.POST_STATE_CONFLICT);
        }
        // 重试落库时 Lua 的 delta 可能为 0，按 MySQL 实际的 0 → 1 变化发送通知。
        if (dbDelta == 1) {
            notificationService.notifyPostLike(userId, authorId, postId, version);
        }
    }
}
