package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.post.mapper.PostLikeMapper;
import org.example.onlinechat.post.pojo.entity.Post;
import org.example.onlinechat.post.pojo.entity.PostLike;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PostListLikeService {
    private final PostLikeMapper postLikeMapper;

    public boolean signedIn(LoginUser viewer) {
        return viewer != null && viewer.userId() != null && viewer.userId() > 0;
    }

    public Set<Integer> likedIds(List<Post> posts, LoginUser viewer) {
        if (!signedIn(viewer) || posts.isEmpty()) return Set.of();
        var ids = posts.stream().map(Post::getPostId).collect(Collectors.toSet());
        return postLikeMapper.selectList(new LambdaQueryWrapper<PostLike>()
                        .select(PostLike::getPostId)
                        .eq(PostLike::getUserId, viewer.userId())
                        .eq(PostLike::getStatus, 1)
                        .in(PostLike::getPostId, ids))
                .stream().map(PostLike::getPostId).collect(Collectors.toSet());
    }
}
