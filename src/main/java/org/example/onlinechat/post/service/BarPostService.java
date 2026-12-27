package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.bar.service.BarAccessService;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.bar.mapper.BarMapper;
import org.example.onlinechat.common.exception.BusinessException;
import org.example.onlinechat.common.exception.ErrorCode;
import org.example.onlinechat.common.utils.ContentVisibility;
import org.example.onlinechat.config.DefaultAvatarUtils;
import org.example.onlinechat.post.mapper.PostMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.vo.GetBarPostsVo;
import org.example.onlinechat.post.pojo.vo.PostAuthorVo;
import org.example.onlinechat.user.mapper.UserMapper;
import org.example.onlinechat.user.pojo.entity.User;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BarPostService {

    private final BarMapper barMapper;
    private final PostMapper postMapper;
    private final UserMapper userMapper;
    private final PostListLikeService listLikes;
    private final BarAccessService access;

    @Transactional(readOnly = true)
    public IPage<GetBarPostsVo> getBarPosts(Integer barId, Integer page, LoginUser loginUser)
    {
         /*
          *配置分页查询，先配置MyBaits_plus配置项,位置config/MybatisPlusConfig
         * */
        if(barId==null||barId<=0){
            throw new BusinessException(
                    ErrorCode.VALIDATION_FAILED, "吧不存在");
        }
        if(page<1){
            throw new BusinessException(
                    ErrorCode.VALIDATION_FAILED, "页数信息错误");
        }

        access.requireRead(barId, loginUser);
        if (!ContentVisibility.isBarVisible(barMapper.selectById(barId))) {
            throw new BusinessException(ErrorCode.BAR_NOT_FOUND);
        }
        LambdaQueryWrapper<Post> wrapper=new LambdaQueryWrapper<>();
        /*
        * 配置查询规则:
        * 先指定查询字段:Post下的postId,barId,authorId,title,createTime,count
        * 再指定匹配规则和排序规则:按创建时间降序排序，时间相同按PostId降序
        * */
        wrapper.select(
                Post::getPostId,
                Post::getBarId,
                Post::getAuthorId,
                Post::getTitle,
                Post::getCreateTime,
                Post::getCount, Post::getLikeCount
                )
                .eq(Post::getBarId, barId)
                .eq(Post::getStatus, 1)
                .eq(Post::getModerationStatus, 1)
                .orderByDesc(Post::getCreateTime, Post::getPostId);

        Page<Post> result=postMapper.selectPage(
                new Page<Post>(page,20),
                wrapper
        );//分页查询

        //查询作者对应的信息
        Set<Integer> authorIds = result.getRecords().stream()
                .map(Post::getAuthorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());


        Map<Integer, User> authors = authorIds.isEmpty()
                ? Map.of()
                : userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getUserId, User::getUsername, User::getAvatar)
                        .in(User::getUserId, authorIds))
                    .stream()
                    .collect(Collectors.toMap(User::getUserId, Function.identity()));
        /*
        * 流式处理数据，返回集合
        * */
        Set<Integer> likedIds = listLikes.likedIds(result.getRecords(), loginUser);
        return result.convert(
                post->{
                    GetBarPostsVo vo = new GetBarPostsVo();
                    BeanUtils.copyProperties(post, vo);
                    vo.setCount(post.getCount() == null ? 0L : post.getCount());
                    vo.setLikeCount(post.getLikeCount() == null ? 0L : post.getLikeCount());
                    vo.setLiked(likedIds.contains(post.getPostId()));
                    vo.setCanLike(listLikes.signedIn(loginUser));
                    User user = post.getAuthorId() == null
                            ? null : authors.get(post.getAuthorId());
                    PostAuthorVo author = new PostAuthorVo();
                    author.setUserId(post.getAuthorId());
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
