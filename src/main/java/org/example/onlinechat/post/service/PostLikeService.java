package org.example.onlinechat.post.service;

import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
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
        if (!Integer.valueOf(1).equals(postMapper.findStatus(postId))) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }

        String target = "{" + postId + "}";
        List<String> keys = List.of(
                RedisCommonString.USER_LIKE_KEY.getKey() + target,
                RedisCommonString.POST_LIKE_KEY.getKey() + target,
                RedisCommonString.POST_LIKE_VERSION_KEY.getKey() + target,
                RedisCommonString.USER_LIKED_POSTS_KEY.getKey() + "{" + userId + "}");
        List<?> result = stringRedisTemplate.execute(
                POST_LIKE_SCRIPT, keys, userId.toString(), status.toString(), postId.toString());
        if (result == null || result.size() != 3 || !(result.get(0) instanceof Long delta)
                || !(result.get(1) instanceof Long count) || !(result.get(2) instanceof Long version)
                || count < 0 || version < 0 || (delta != 0 && delta != 2 * status - 1)
                || (version == 0 && (delta != 0 || status != 0))) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        // 从未点过赞时首次取消，无需创建空关系。
        if (version == 0) return;
        transactionTemplate.executeWithoutResult(tx -> syncLikeToDatabase(postId, userId, status, version));
    }

    private void syncLikeToDatabase(Integer postId, Integer userId, int status, long version) {
        postLikeMapper.initLike(postId, userId);
        PostLike old = postLikeMapper.getLikeForUpdate(postId, userId);
        if (old == null) throw new BusinessException(ErrorCode.UPDATE_FAILED);
        if (old.getVersion() >= version) return;

        // 乱序时可能跳过中间版本，必须按数据库实际状态计算差值。
        int dbDelta = status - old.getStatus();
        if (postLikeMapper.updateLikeStatus(postId, userId, status, version) != 1) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        if (dbDelta == 0) {
            // 仅推进版本也要确认帖子仍公开。
            if (!Integer.valueOf(1).equals(postMapper.readStatusForShare(postId))) {
                throw new BusinessException(ErrorCode.POST_STATE_CONFLICT);
            }
        } else if (postMapper.updateLikeCount(postId, dbDelta) != 1) {
            throw new BusinessException(ErrorCode.POST_STATE_CONFLICT);
        }
    }
}
