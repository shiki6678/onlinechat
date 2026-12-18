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
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.GetUserPostsVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserPostService {

    private final UserMapper userMapper;
    private final PostMapper postMapper;
    private final BarMapper barMapper;
    private final PostListLikeService listLikes;

    public IPage<GetUserPostsVo> getUserPosts(Integer userId, Integer page, LoginUser loginUser) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "用户 ID 不正确");
        }
        if (page == null || page < 1) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "页数信息错误");
        }
        User user = userMapper.selectById(userId);
        if (user == null || !Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        // 本人仅查看公开和隐藏帖子；管理员屏蔽及其他状态对所有访问者均不可见。
        boolean isSelf = loginUser != null && userId.equals(loginUser.userId());
        LambdaQueryWrapper<Post> wrapper = new LambdaQueryWrapper<Post>()
                .select(Post::getPostId, Post::getTitle, Post::getCreateTime, Post::getBarId, Post::getStatus, Post::getCount, Post::getLikeCount)
                .eq(Post::getAuthorId, userId);
        if (isSelf) {
            wrapper.in(Post::getStatus, 1, 2);
        } else {
            wrapper.eq(Post::getStatus, 1);
        }
        wrapper.orderByDesc(Post::getCreateTime, Post::getPostId);
        Page<Post> result = postMapper.selectPage(new Page<>(page, 20), wrapper);

        Set<Integer> barIds = result.getRecords().stream()
                .map(Post::getBarId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Integer, Bar> bars = barIds.isEmpty()
                ? Map.of()
                : barMapper.selectList(new LambdaQueryWrapper<Bar>()
                        .select(Bar::getBarId, Bar::getBarName)
                        .in(Bar::getBarId, barIds))
                    .stream()
                    .collect(Collectors.toMap(Bar::getBarId, Function.identity()));

        Set<Integer> likedIds = listLikes.likedIds(result.getRecords(), loginUser);
        return result.convert(post -> {
            GetUserPostsVo vo = new GetUserPostsVo();
            vo.setPostId(post.getPostId());
            vo.setTitle(post.getTitle());
            vo.setCreateTime(post.getCreateTime());
            vo.setBarId(post.getBarId());
            vo.setStatus(post.getStatus());
            vo.setCount(post.getCount() == null ? 0L : post.getCount());
            vo.setLikeCount(post.getLikeCount() == null ? 0L : post.getLikeCount());
                    vo.setLiked(likedIds.contains(post.getPostId()));
                    vo.setCanLike(listLikes.signedIn(loginUser) && Integer.valueOf(1).equals(post.getStatus()));
            Bar bar = post.getBarId() == null ? null : bars.get(post.getBarId());
            vo.setBarName(bar == null ? "未知吧" : bar.getBarName());
            return vo;
        });
    }
}
