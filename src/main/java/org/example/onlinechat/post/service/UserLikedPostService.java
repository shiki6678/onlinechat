package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.common.RedisCommonString;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.GetUserPostsVo;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserLikedPostService {
    private final StringRedisTemplate redis;
    private final PostMapper posts;
    private final BarMapper bars;

    public IPage<GetUserPostsVo> getLikes(Integer page, LoginUser viewer) {
        if (viewer == null || viewer.userId() == null) throw new BusinessException(ErrorCode.AUTH_REQUIRED);
        if (viewer.userId() <= 0 || page == null || page <= 0) throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        int userId = viewer.userId();
        var members = redis.opsForZSet().reverseRange(
                RedisCommonString.USER_LIKED_POSTS_KEY.getKey() + "{" + userId + "}", 0, -1);
        var ids = members == null ? java.util.List.<Integer>of() : members.stream()
                .filter(id -> id.matches("[1-9]\\d{0,9}"))
                .map(Long::parseLong).filter(id -> id <= Integer.MAX_VALUE).map(Long::intValue).toList();
        if (ids.isEmpty()) return new Page<GetUserPostsVo>(page, 20, 0);
        // 先按数据库过滤再分页，隐藏/删除及未提交的缓存成员不会产生空洞和错误总数。
        var query = new LambdaQueryWrapper<Post>()
                .select(Post::getPostId, Post::getTitle, Post::getCreateTime, Post::getBarId,
                        Post::getStatus, Post::getLikeCount, Post::getCount)
                .in(Post::getPostId, ids)
                .and(q -> q.eq(Post::getStatus, 1)
                        .or(n -> n.eq(Post::getStatus, 2).eq(Post::getAuthorId, userId)))
                .apply("EXISTS (SELECT 1 FROM post_like pl WHERE pl.post_id = post.post_id AND pl.user_id = {0} AND pl.status = 1)", userId)
                .last("ORDER BY FIELD(post_id," + ids.stream().map(String::valueOf).collect(Collectors.joining(",")) + ")");
        var result = posts.selectPage(new Page<Post>(page, 20), query);
        var barIds = result.getRecords().stream().map(Post::getBarId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, Bar> barMap = barIds.isEmpty() ? Map.of() :
                bars.selectList(new LambdaQueryWrapper<Bar>().select(Bar::getBarId, Bar::getBarName)
                        .in(Bar::getBarId, barIds)).stream().collect(Collectors.toMap(Bar::getBarId, Function.identity()));
        return result.convert(post -> {
            var vo = new GetUserPostsVo();
            vo.setPostId(post.getPostId()); vo.setTitle(post.getTitle()); vo.setCreateTime(post.getCreateTime());
            vo.setBarId(post.getBarId()); vo.setStatus(post.getStatus());
            vo.setBarName(barMap.containsKey(post.getBarId()) ? barMap.get(post.getBarId()).getBarName() : "未知吧");
            vo.setCount(post.getCount() == null ? 0L : post.getCount());
            vo.setLikeCount(post.getLikeCount() == null ? 0L : post.getLikeCount());
            vo.setLiked(true); vo.setCanLike(post.getStatus() == 1);
            return vo;
        });
    }
}
