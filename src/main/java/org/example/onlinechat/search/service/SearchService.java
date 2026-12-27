package org.example.onlinechat.search.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.post.service.PostListLikeService;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.post.service.PostListQuery;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.BarInfoVo;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;
import org.example.onlinechat.search.pojo.vo.GetSearchBarVo;
import org.example.onlinechat.search.pojo.vo.GetSearchPostVo;
import org.example.onlinechat.search.pojo.vo.GetSearchUserVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SearchService {

    private final PostMapper postMapper;
    private final UserMapper userMapper;
    private final BarMapper barMapper;
    private final PostListLikeService listLikes;

    private String buildSearchPattern(String keyword, Integer page) {
        if (page == null || page <= 0 || keyword == null || keyword.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        String term = keyword.strip();
        if (term.length() > 50) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        // 显式指定 ! 为 LIKE 转义符，反斜杠按普通字符匹配。
        return "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    public IPage<GetSearchUserVo> getUserSearch(String keyword, Integer page) {
        String pattern = buildSearchPattern(keyword, page);
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<User>()
                .select(User::getUserId, User::getUsername, User::getAvatar, User::getBio)
                .eq(User::getStatus, 1)
                .apply("username LIKE {0} ESCAPE '!'", pattern)
                .orderByDesc(User::getCreateTime, User::getUserId);
        Page<User> results = userMapper.selectPage(new Page<>(page, 20), wrapper);
        return results.convert(user -> {
            GetSearchUserVo vo = new GetSearchUserVo();
            BeanUtils.copyProperties(user, vo);
            if (vo.getAvatar() == null || vo.getAvatar().isBlank()) {
                vo.setAvatar(DefaultAvatarUtils.USER_DEFAULT_AVATAR);
            }
            return vo;
        });
    }

    public IPage<GetSearchBarVo> getBarSearch(String keyword, Integer page, LoginUser viewer) {
        String pattern = buildSearchPattern(keyword, page);
        LambdaQueryWrapper<Bar> wrapper = BarAccessService.visibleBars(viewer)
                .select(Bar::getBarId, Bar::getBarName, Bar::getBarAvatar, Bar::getBarBio)
                .apply("bar_name LIKE {0} ESCAPE '!'", pattern)
                .orderByDesc(Bar::getCreateTime, Bar::getBarId);
        Page<Bar> results = barMapper.selectPage(new Page<>(page, 20), wrapper);
        return results.convert(bar -> {
            GetSearchBarVo vo = new GetSearchBarVo();
            BeanUtils.copyProperties(bar, vo);
            if (vo.getBarAvatar() == null || vo.getBarAvatar().isBlank()) {
                vo.setBarAvatar(DefaultAvatarUtils.BAR_DEFAULT_AVATAR);
            }
            return vo;
        });
    }

    public IPage<GetSearchPostVo> getPostSearch(String keyword, Integer page, LoginUser loginUser) {
        String pattern = buildSearchPattern(keyword, page);
        var wrapper = PostListQuery.publicPosts(loginUser)
                .select(
                        Post::getPostId,
                        Post::getBarId,
                        Post::getAuthorId,
                        Post::getTitle,
                        Post::getCreateTime,
                        Post::getCount, Post::getLikeCount)
                .and(query -> query.apply("content LIKE {0} ESCAPE '!'", pattern)
                        .or()
                        .apply("title LIKE {0} ESCAPE '!'", pattern))
                .orderByDesc(Post::getCreateTime, Post::getPostId);
        Page<Post> results = postMapper.selectPage(new Page<Post>(page, 20), wrapper);

        Set<Integer> authors = results.getRecords().stream()
                .map(Post::getAuthorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<Integer> barIds = results.getRecords().stream()
                .map(Post::getBarId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Integer, User> users = authors.isEmpty()
                ? Map.of()
                : userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getUserId, User::getUsername, User::getAvatar)
                        .in(User::getUserId, authors))
                .stream()
                .collect(Collectors.toMap(User::getUserId, Function.identity()));
        Map<Integer, Bar> bars = barIds.isEmpty()
                ? Map.of()
                : barMapper.selectList(new LambdaQueryWrapper<Bar>()
                        .select(Bar::getBarId, Bar::getBarName, Bar::getBarAvatar)
                        .in(Bar::getBarId, barIds))
                .stream()
                .collect(Collectors.toMap(Bar::getBarId, Function.identity()));

        Set<Integer> likedIds = listLikes.likedIds(results.getRecords(), loginUser);
        return results.convert(
                post -> {
                    GetSearchPostVo vo = new GetSearchPostVo();
                    BeanUtils.copyProperties(post, vo);
                    vo.setCount(post.getCount() == null ? 0L : post.getCount());
                    vo.setLikeCount(post.getLikeCount() == null ? 0L : post.getLikeCount());
                    vo.setLiked(likedIds.contains(post.getPostId()));
                    vo.setCanLike(listLikes.signedIn(loginUser));
                    User user = post.getAuthorId() == null
                            ? null : users.get(post.getAuthorId());
                    PostAuthorVo author = new PostAuthorVo();
                    author.setUserId(post.getAuthorId());

                    Bar bar = post.getBarId() == null
                            ? null : bars.get(post.getBarId());
                    BarInfoVo barInfoVo = new BarInfoVo();
                    if (bar != null) {
                        BeanUtils.copyProperties(bar, barInfoVo);
                    } else {
                        barInfoVo.setBarAvatar(DefaultAvatarUtils.BAR_DEFAULT_AVATAR);
                        barInfoVo.setBarId(post.getBarId());
                        barInfoVo.setBarName("未知");
                    }
                    vo.setBarInfo(barInfoVo);

                    if (user != null) {
                        author.setUsername(user.getUsername());
                        author.setAvatar(user.getAvatar());
                    } else {
                        author.setUsername("未知用户");
                        author.setAvatar(DefaultAvatarUtils.USER_DEFAULT_AVATAR);
                    }
                    vo.setAuthor(author);
                    return vo;
                }
        );
    }
}
