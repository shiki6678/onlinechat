package org.example.onlinechat.post.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.example.onlinechat.common.LoginUser;
import org.example.onlinechat.post.pojo.entity.Post;

/** 跨吧列表在分页前统一过滤，避免被屏蔽的记录占用页内名额或计入总数。 */
public final class PostListQuery {
    private PostListQuery() {}

    private static LambdaQueryWrapper<Post> unblocked(Integer viewerId) {
        return new LambdaQueryWrapper<Post>()
                .eq(Post::getModerationStatus, 1)
                .notExists(viewerId != null, "SELECT 1 FROM bar_blacklist x WHERE x.bar_id=post.bar_id AND x.user_id={0} AND x.status=0", viewerId)
                .exists("SELECT 1 FROM bar b WHERE b.bar_id = post.bar_id AND b.status = 1");
    }

    public static LambdaQueryWrapper<Post> publicPosts(LoginUser viewer) {
        return unblocked(viewer == null ? null : viewer.userId()).eq(Post::getStatus, 1);
    }

    static LambdaQueryWrapper<Post> byAuthor(Integer authorId, LoginUser viewer) {
        var query = viewer != null && authorId.equals(viewer.userId())
                ? unblocked(authorId).in(Post::getStatus, 1, 2) : publicPosts(viewer);
        return query.eq(Post::getAuthorId, authorId);
    }

    public static LambdaQueryWrapper<Post> readableBy(int viewerId) {
        return unblocked(viewerId).and(q -> q.eq(Post::getStatus, 1)
                .or(hidden -> hidden.eq(Post::getStatus, 2).eq(Post::getAuthorId, viewerId)));
    }
}
