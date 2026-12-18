package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.bar.pojo.entity.Bar;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.BarInfoVo;
import org.example.onlinechat.post.pojo.vo.GetRecommendVo;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RecommendService {

    private final PostMapper postMapper;
    private final UserMapper userMapper;
    private final BarMapper barMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final PostListLikeService listLikes;
    public IPage<GetRecommendVo> getRecommend(Integer page, LoginUser loginUser) {






        //数据不存在
        if(page<=0){
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        LambdaQueryWrapper<Post> wrapper=new LambdaQueryWrapper<>();
        wrapper.select(
                Post::getPostId,
                Post::getBarId,
                Post::getAuthorId,
                Post::getTitle,
                Post::getCreateTime,
                Post::getCount, Post::getLikeCount
                )
                .eq(Post::getStatus, 1)
                .orderByDesc(Post::getCount,Post::getCreateTime,Post::getPostId);
        Page<Post> results=postMapper.selectPage(new Page<Post>(page,20),wrapper);//分页查询

        Set<Integer> authors=results.getRecords().stream()
                .map(Post::getAuthorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Integer> barIds=results.getRecords().stream()
                .map(Post::getBarId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Integer, User>users=authors.isEmpty()
                ?Map.of()
                : userMapper.selectList(new LambdaQueryWrapper<User>()
                .select(User::getUserId, User::getUsername, User::getAvatar)
                .in(User::getUserId, authors))
                .stream()
                .collect(Collectors.toMap(User::getUserId, Function.identity()));
        Map<Integer, Bar>bars=barIds.isEmpty()
                ?Map.of()
                : barMapper.selectList(new LambdaQueryWrapper<Bar>()
                        .select(Bar::getBarId, Bar::getBarName, Bar::getBarAvatar)
                        .in(Bar::getBarId, barIds))
                .stream()
                .collect(Collectors.toMap(Bar::getBarId, Function.identity()));
        Set<Integer> likedIds = listLikes.likedIds(results.getRecords(), loginUser);
        return results.convert(
                post -> {
                    GetRecommendVo vo=new GetRecommendVo();
                    BeanUtils.copyProperties(post,vo);
                    vo.setCount(post.getCount() == null ? 0L : post.getCount());
                    vo.setLikeCount(post.getLikeCount() == null ? 0L : post.getLikeCount());
                    vo.setLiked(likedIds.contains(post.getPostId()));
                    vo.setCanLike(listLikes.signedIn(loginUser));
                    User user = post.getAuthorId() == null
                            ? null : users.get(post.getAuthorId());
                    PostAuthorVo author = new PostAuthorVo();
                    author.setUserId(post.getAuthorId());

                    Bar bar=post.getBarId()==null
                            ?null:bars.get(post.getBarId());
                    BarInfoVo barInfoVo=new BarInfoVo();
                    if(bar!=null){
                        BeanUtils.copyProperties(bar,barInfoVo);
                    } else{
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
