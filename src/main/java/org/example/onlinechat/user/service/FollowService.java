package org.example.onlinechat.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.notification.service.NotificationService;
import org.example.onlinechat.user.mapper.FollowMapper;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.example.onlinechat.user.pojo.vo.FollowStateVo;
import org.example.onlinechat.user.pojo.vo.FriendVo;
import org.example.onlinechat.user.pojo.vo.FollowCountsVo;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class FollowService {
    private enum RelationKind { FOLLOWING, FRIENDS, FOLLOWERS }
    private final StringRedisTemplate redis;
    private final FollowMapper follows;
    private final UserMapper users;
    private final TransactionTemplate transactionTemplate;
    private final NotificationService notificationService;
    private static final DefaultRedisScript<List> SCRIPT = new DefaultRedisScript<>();
    static {
        SCRIPT.setLocation(new ClassPathResource("followUser.lua"));
        SCRIPT.setResultType(List.class);
    }
    private int actor(LoginUser viewer) {
        if (viewer == null || viewer.userId() == null) throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        if (viewer.userId() <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        return viewer.userId();
    }
    private User target(Integer id) {
        if (id == null || id <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        User user = users.selectById(id);
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        return user;
    }
    public void setFollow(Integer targetId, Integer status, LoginUser viewer) {
        int userId = actor(viewer);
        if (targetId == null || targetId <= 0 || targetId == userId || status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        target(userId);
        User targetUser = users.selectById(targetId);
        if (targetUser == null || (status == 1 && !Integer.valueOf(1).equals(targetUser.getStatus()))) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        var keys = List.of(RedisCommonString.USER_FOLLOWING_KEY.taggedKey(userId),
                RedisCommonString.USER_FOLLOWERS_KEY.taggedKey(targetId),
                RedisCommonString.USER_FOLLOW_VERSION_KEY.taggedKey(userId));
        List<?> result = redis.execute(SCRIPT, keys, Integer.toString(userId), targetId.toString(), status.toString());
        if (result == null || result.size() != 2 || !(result.get(0) instanceof Long delta) ||
                !(result.get(1) instanceof Long version) || version < 0 ||
                (delta != 0 && delta != 2 * status - 1) || (version == 0 && (delta != 0 || status != 0))) {
            throw new BusinessException(ErrorCode.UPDATE_FAILED);
        }
        if (status == 0) {
            // 保留取关版本，防止迟到的关注请求重新生效。
            follows.upsert(userId, targetId, 0, version);
            return;
        }
        transactionTemplate.executeWithoutResult(tx -> syncFollow(userId, targetId, version));
    }

    private void syncFollow(int userId, int targetId, long version) {
        // 首次关注也要先锁定唯一关系行。版本 0 不会覆盖已有记录。
        follows.upsert(userId, targetId, 0, 0);
        Integer previous = follows.findOlderStatusForUpdate(userId, targetId, version);
        if (previous == null) return; // 相同或更高版本已落库

        follows.upsert(userId, targetId, 1, version);
        // Redis 重试时 delta 可能为 0，按数据库实际状态变化发送通知。
        if (previous == 0) {
            notificationService.notifyUserFollow(userId, targetId, version);
        }
    }

    @Transactional(readOnly = true)
    public FollowStateVo state(Integer targetId, LoginUser viewer) {
        target(targetId);
        int userId = actor(viewer);
        if (userId == targetId) return new FollowStateVo(false, false, false, false);
        boolean following = follows.follows(userId, targetId);
        boolean followedBy = follows.follows(targetId, userId);
        return new FollowStateVo(following, followedBy, following && followedBy, true);
    }
    public IPage<FriendVo> friends(Integer page, LoginUser viewer) {
        return list(page, viewer, RelationKind.FRIENDS);
    }
    public IPage<FriendVo> following(Integer page, LoginUser viewer) {
        return list(page, viewer, RelationKind.FOLLOWING);
    }
    public IPage<FriendVo> followers(Integer page, LoginUser viewer) {
        return list(page, viewer, RelationKind.FOLLOWERS);
    }
    public FollowCountsVo counts(Integer userId) {
        return new FollowCountsVo(users.selectCount(relationQuery(userId, RelationKind.FOLLOWING)),
                users.selectCount(relationQuery(userId, RelationKind.FRIENDS)),
                users.selectCount(relationQuery(userId, RelationKind.FOLLOWERS)));
    }
    private IPage<FriendVo> list(Integer page, LoginUser viewer, RelationKind kind) {
        int userId = actor(viewer);
        if (page == null || page <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        target(userId);
        return users.selectPage(new Page<User>(page, 20), relationQuery(userId, kind)
                .select(User::getUserId, User::getUsername, User::getAvatar, User::getBio).orderByDesc(User::getUserId))
                .convert(user -> new FriendVo(user.getUserId(), user.getUsername(),
                    user.getAvatar() == null || user.getAvatar().isBlank() ? DefaultAvatarUtils.USER_DEFAULT_AVATAR : user.getAvatar(),
                    user.getBio()));
    }
    private LambdaQueryWrapper<User> relationQuery(Integer userId, RelationKind kind) {
        var followingKey = RedisCommonString.USER_FOLLOWING_KEY.taggedKey(userId);
        var followersKey = RedisCommonString.USER_FOLLOWERS_KEY.taggedKey(userId);
        var members = kind == RelationKind.FRIENDS ? redis.opsForSet().intersect(followingKey, followersKey) :
                redis.opsForSet().members(kind == RelationKind.FOLLOWERS ? followersKey : followingKey);
        var ids = members == null ? List.<Integer>of() : members.stream()
                .filter(id -> id.matches("[1-9]\\d{0,9}")).map(Long::parseLong)
                .filter(id -> id <= Integer.MAX_VALUE && id.longValue() != userId.longValue()).map(Long::intValue).toList();
        var query = new LambdaQueryWrapper<User>().eq(User::getStatus, 1);
        if (ids.isEmpty()) return query.eq(User::getUserId, -1);
        query.in(User::getUserId, ids);
        if (kind == RelationKind.FRIENDS) query.apply("""
                    (SELECT COUNT(*) FROM user_follow f WHERE f.status=1 AND
                    ((f.user_id={0} AND f.target_user_id=user.user_id) OR
                     (f.user_id=user.user_id AND f.target_user_id={0}))) = 2
                    """, userId);
        else if (kind == RelationKind.FOLLOWERS)
            query.apply("EXISTS (SELECT 1 FROM user_follow f WHERE f.user_id=user.user_id AND f.target_user_id={0} AND f.status=1)", userId);
        else query.apply("EXISTS (SELECT 1 FROM user_follow f WHERE f.user_id={0} AND f.target_user_id=user.user_id AND f.status=1)", userId);
        return query;
    }
}
